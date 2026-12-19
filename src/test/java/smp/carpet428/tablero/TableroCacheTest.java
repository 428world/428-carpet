package smp.carpet428.tablero;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/** Cada cliente guarda el Tablero 10 s; si Trello falla enseña la última copia con un aviso. */
class TableroCacheTest {
    private static final Tablero A = new Tablero("Proyecto", List.of());
    private static final Tablero B = new Tablero("Proyecto v2", List.of());

    /** Trello falso: responde en orden lo que se le pone en cola y cuenta las peticiones. */
    private static final class FakeTrello implements TableroCache.Fetcher {
        final Deque<Object> answers = new ArrayDeque<>();
        final List<Cambio> aplicados = new java.util.ArrayList<>();
        TrelloException fallo;
        int calls;
        String lastBoard;

        @Override public void apply(Cambio cambio, String token) throws TrelloException {
            aplicados.add(cambio);
            if (fallo != null) throw fallo;
        }

        @Override public Tablero fetch(String boardId, String token) throws TrelloException {
            calls++;
            lastBoard = boardId;
            Object next = answers.removeFirst();
            if (next instanceof TrelloException e) throw e;
            return (Tablero) next;
        }
    }

    private long now = 1_000_000;
    private final FakeTrello trello = new FakeTrello();
    private final TableroCache cache = new TableroCache(trello, Runnable::run, () -> now);

    @Test
    void sinCopiaPideElTableroAlAbrir() {
        trello.answers.add(A);
        cache.open("Ab12Cd34", "tok");
        assertEquals(A, cache.state().tablero());
        assertNull(cache.state().problema());
        assertEquals("Ab12Cd34", trello.lastBoard);
    }

    @Test
    void dentroDe10sNoVuelveAPedir() {
        trello.answers.add(A);
        cache.open("Ab12Cd34", "tok");
        now += 9_000;
        cache.open("Ab12Cd34", "tok");
        assertEquals(1, trello.calls);
    }

    @Test
    void pasados10sPideOtraVezYEnseñaLaCopiaMientras() {
        trello.answers.add(A);
        cache.open("Ab12Cd34", "tok");
        now += 11_000;
        trello.answers.add(B);
        cache.open("Ab12Cd34", "tok");
        assertEquals(2, trello.calls);
        assertEquals(B, cache.state().tablero());
        assertEquals(now, cache.state().actualizado());
    }

    @Test
    void siTrelloFallaSeQuedaLaUltimaCopiaConAviso() {
        trello.answers.add(A);
        cache.open("Ab12Cd34", "tok");
        long first = now;
        now += 120_000;
        trello.answers.add(new TrelloException(TrelloException.Kind.FALLO, "HTTP 503"));
        cache.open("Ab12Cd34", "tok");
        assertEquals(A, cache.state().tablero());
        assertEquals(first, cache.state().actualizado(), "para el aviso «Actualizado hace X min»");
        assertEquals(TrelloException.Kind.FALLO, cache.state().problema());
    }

    @Test
    void siFallaSinCopiaNoHayTablero() {
        trello.answers.add(new TrelloException(TrelloException.Kind.FALLO, "sin red"));
        cache.open("Ab12Cd34", "tok");
        assertNull(cache.state().tablero());
        assertEquals(TrelloException.Kind.FALLO, cache.state().problema());
    }

    @Test
    void alReabrirTrasUnFalloSeReintentaYa() {
        trello.answers.add(new TrelloException(TrelloException.Kind.FALLO, "sin red"));
        cache.open("Ab12Cd34", "tok");
        trello.answers.add(A);
        cache.open("Ab12Cd34", "tok");
        assertEquals(A, cache.state().tablero());
        assertNull(cache.state().problema());
    }

    @Test
    void conLaSeccionAbiertaReleeCada10sTambienTrasUnFallo() {
        trello.answers.add(A);
        cache.open("Ab12Cd34", "tok");
        for (int i = 0; i < 9; i++) {
            now += 1_000;
            cache.refrescar("Ab12Cd34", "tok");
        }
        assertEquals(1, trello.calls);
        now += 1_000;
        trello.answers.add(new TrelloException(TrelloException.Kind.FALLO, "sin red"));
        cache.refrescar("Ab12Cd34", "tok");
        cache.refrescar("Ab12Cd34", "tok");
        assertEquals(2, trello.calls, "un fallo no se reintenta en cada frame");
        now += 10_000;
        trello.answers.add(B);
        cache.refrescar("Ab12Cd34", "tok");
        assertEquals(B, cache.state().tablero());
        assertNull(cache.state().problema());
    }

    @Test
    void unaLecturaEmpezadaAntesDeUnCambioNoLoPisa() {
        List<Runnable> lecturas = new java.util.ArrayList<>();
        TableroCache[] ref = new TableroCache[1];
        boolean[] primera = {true};
        Tablero conElCambio = new Tablero("Con el cambio", List.of());
        ref[0] = new TableroCache((b, t) -> {
            if (!primera[0]) return conElCambio;
            primera[0] = false;
            // Mientras esta lectura va de camino, el jugador hace un cambio y se confirma.
            ref[0].aplicar(b, t, new Cambio.Crear("L1", "x"), e -> {});
            return A;
        }, lecturas::add, Runnable::run, () -> now);
        ref[0].open("Ab12Cd34", "tok");
        lecturas.get(0).run();
        assertEquals(conElCambio, ref[0].state().tablero());
    }

    @Test
    void sinAccesoNoEnseñaLaCopia() {
        trello.answers.add(A);
        cache.open("Ab12Cd34", "tok");
        now += 11_000;
        trello.answers.add(new TrelloException(TrelloException.Kind.SIN_ACCESO, "unauthorized permission requested"));
        cache.open("Ab12Cd34", "tok");
        assertNull(cache.state().tablero());
        assertEquals(TrelloException.Kind.SIN_ACCESO, cache.state().problema());
    }

    @Test
    void sesionAnuladaLoAvisa() {
        trello.answers.add(new TrelloException(TrelloException.Kind.SESION_INVALIDA, "invalid token"));
        cache.open("Ab12Cd34", "tok");
        assertEquals(TrelloException.Kind.SESION_INVALIDA, cache.state().problema());
    }

    @Test
    void otroTableroDescartaLaCopia() {
        trello.answers.add(A);
        cache.open("Ab12Cd34", "tok");
        trello.answers.add(B);
        cache.open("Otro1234", "tok");
        assertEquals(2, trello.calls);
        assertEquals(B, cache.state().tablero());
    }

    @Test
    void otraSesionDescartaLaCopia() {
        trello.answers.add(A);
        cache.open("Ab12Cd34", "tok");
        trello.answers.add(B);
        cache.open("Ab12Cd34", "otro-token");
        assertEquals(2, trello.calls);
    }

    @Test
    void mientrasCargaNoLanzaOtraPeticion() {
        java.util.List<Runnable> pending = new java.util.ArrayList<>();
        TableroCache slow = new TableroCache(trello, pending::add, () -> now);
        slow.open("Ab12Cd34", "tok");
        slow.open("Ab12Cd34", "tok");
        assertEquals(1, pending.size());
        assertTrue(slow.state().cargando());
        trello.answers.add(A);
        pending.get(0).run();
        assertFalse(slow.state().cargando());
        assertEquals(A, slow.state().tablero());
    }

    // Respuestas de error de la API de Trello, según su documentación.

    @Test
    void tokenAnuladoEsSesionInvalida() {
        assertEquals(TrelloException.Kind.SESION_INVALIDA, TrelloException.fromResponse(401, "invalid token").kind());
    }

    @Test
    void tableroSinPermisoOInexistenteEsSinAcceso() {
        assertEquals(TrelloException.Kind.SIN_ACCESO, TrelloException.fromResponse(401, "unauthorized permission requested").kind());
        assertEquals(TrelloException.Kind.SIN_ACCESO, TrelloException.fromResponse(404, "The requested resource was not found.").kind());
        assertEquals(TrelloException.Kind.SIN_ACCESO, TrelloException.fromResponse(400, "invalid id").kind());
    }

    @Test
    void limiteYErroresDelServidorSonFallo() {
        assertEquals(TrelloException.Kind.FALLO, TrelloException.fromResponse(429, "API_TOKEN_LIMIT_EXCEEDED").kind());
        assertEquals(TrelloException.Kind.FALLO, TrelloException.fromResponse(503, "").kind());
    }

    private static final Tablero CON_TARJETA = new Tablero("Proyecto", List.of(new Tablero.Lista("L1", "Hacer", List.of(
        new Tablero.Tarjeta("C1", "Vieja", "", "", List.of(), null, null, false, null, null, List.of(), List.of(), List.of(), List.of(), List.of())))));

    @Test
    void unCambioSeVeAlMomentoSeMandaYLuegoSeRelee() {
        Cambio cambio = new Cambio.Renombrar("C1", "Nueva");
        TableroCache[] ref = new TableroCache[1];
        Executor writer = r -> {
            // Antes de mandarlo a Trello ya se ve el título nuevo.
            assertEquals("Nueva", ref[0].state().tablero().listas().get(0).tarjetas().get(0).name());
            assertTrue(ref[0].guardando());
            r.run();
        };
        ref[0] = new TableroCache(trello, Runnable::run, writer, () -> now);
        trello.answers.add(CON_TARJETA);
        ref[0].open("Ab12Cd34", "tok");
        Tablero releido = new Tablero("Proyecto releído", List.of());
        trello.answers.add(releido);
        AtomicReference<Object> res = new AtomicReference<>("sin llamar");
        ref[0].aplicar("Ab12Cd34", "tok", cambio, res::set);
        assertEquals(List.of(cambio), trello.aplicados);
        assertNull(res.get(), "sin error");
        assertFalse(ref[0].guardando());
        assertEquals(releido, ref[0].state().tablero(), "se relee para tener lo que de verdad hay en Trello");
    }

    @Test
    void siTrelloRechazaElCambioSeAvisaYSeRelee() {
        trello.answers.add(CON_TARJETA);
        cache.open("Ab12Cd34", "tok");
        trello.fallo = new TrelloException(TrelloException.Kind.SIN_ACCESO, "HTTP 403");
        trello.answers.add(CON_TARJETA);
        AtomicReference<TrelloException> res = new AtomicReference<>();
        cache.aplicar("Ab12Cd34", "tok", new Cambio.Renombrar("C1", "Nueva"), res::set);
        assertEquals(TrelloException.Kind.SIN_ACCESO, res.get().kind());
        assertEquals("Vieja", cache.state().tablero().listas().get(0).tarjetas().get(0).name(), "lo que Trello no aceptó se deshace");
    }

    @Test
    void sinPermisoDeEscrituraElFetcherNoCambiaNada() {
        TableroCache.Fetcher soloLectura = (b, t) -> A;
        assertThrows(TrelloException.class, () -> soloLectura.apply(new Cambio.Crear("L1", "x"), "tok"));
    }
}
