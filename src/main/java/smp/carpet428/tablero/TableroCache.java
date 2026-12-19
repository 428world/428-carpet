package smp.carpet428.tablero;

import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import org.jetbrains.annotations.Nullable;

/**
 * La copia del Tablero de este cliente. Con la Sección abierta, cada 10 s
 * se pide otra en segundo plano y mientras tanto se enseña la vieja. Los cambios del jugador se
 * enseñan al momento, se mandan a Trello de uno en uno y luego se vuelve a leer el Tablero.
 */
public final class TableroCache {
    public static final long FRESH_MS = 10_000;

    /** Lee y cambia el Tablero en Trello; se llama en el hilo del {@link Executor}. */
    @FunctionalInterface
    public interface Fetcher {
        Tablero fetch(String boardId, String token) throws TrelloException;

        default void apply(Cambio cambio, String token) throws TrelloException {
            throw new TrelloException(TrelloException.Kind.FALLO, "solo lectura");
        }
    }

    /**
     * Lo que enseña la pantalla.
     * @param actualizado cuándo se leyó la copia (ms del reloj), para "Actualizado hace X min"
     * @param problema el último error, o null si la última lectura fue bien
     */
    public record State(@Nullable Tablero tablero, long actualizado, TrelloException.@Nullable Kind problema, boolean cargando) {
        static final State EMPTY = new State(null, 0, null, false);
    }

    private final Fetcher fetcher;
    private final Executor executor;
    private final Executor writer;
    private final LongSupplier clock;

    private State state = State.EMPTY;
    private @Nullable String boardId;
    /** Identifica la sesión sin guardar el token: solo su hash. */
    private int sessionHash;
    /** Cambios mandados a Trello que aún no han respondido. */
    private int pendientes;
    /** Sube con cada cambio: una lectura empezada antes no lo tiene y se descarta. */
    private int cambios;
    /** Cuándo acabó la última lectura, bien o mal. */
    private long intento;

    public TableroCache(Fetcher fetcher, Executor executor, LongSupplier clock) {
        this(fetcher, executor, executor, clock);
    }

    /** @param writer donde se mandan los cambios; de un hilo, para que lleguen a Trello en orden */
    public TableroCache(Fetcher fetcher, Executor executor, Executor writer, LongSupplier clock) {
        this.fetcher = fetcher;
        this.executor = executor;
        this.writer = writer;
        this.clock = clock;
    }

    public synchronized State state() { return state; }

    /** Si hay cambios del jugador esperando a Trello. */
    public synchronized boolean guardando() { return pendientes > 0; }

    /**
     * Hace un cambio: se ve al momento en la copia y se manda a Trello. Después se vuelve a leer el
     * Tablero, que deshace lo que Trello no haya aceptado. {@code hecho} recibe null o el error.
     */
    public void aplicar(String boardId, String token, Cambio cambio, Consumer<@Nullable TrelloException> hecho) {
        synchronized (this) {
            if (state.tablero() != null && Objects.equals(this.boardId, boardId)) {
                try {
                    state = new State(cambio.aplicarA(state.tablero()), state.actualizado(), state.problema(), state.cargando());
                } catch (RuntimeException ignored) { }
            }
            pendientes++;
            cambios++;
        }
        writer.execute(() -> {
            TrelloException error = null;
            try {
                fetcher.apply(cambio, token);
            } catch (TrelloException e) {
                error = e;
            } catch (RuntimeException e) {
                error = new TrelloException(TrelloException.Kind.FALLO, e.getClass().getSimpleName());
            }
            boolean ultimo;
            synchronized (this) {
                ultimo = --pendientes == 0;
            }
            // Se relee al acabar el último cambio en cola, para no pisar los que aún esperan.
            if (ultimo && (error == null || error.kind() != TrelloException.Kind.SESION_INVALIDA)) load(boardId, token);
            hecho.accept(error);
        });
    }

    /** Olvida la copia (al cerrar sesión o salir del servidor). */
    public synchronized void clear() {
        state = State.EMPTY;
        boardId = null;
        sessionHash = 0;
    }

    /** Al abrir la Sección: pide el Tablero si la copia no vale; si la última lectura falló, reintenta ya. */
    public void open(String boardId, String token) {
        pedir(boardId, token, false);
    }

    /** Con la Sección abierta, en cada frame: relee cada {@link #FRESH_MS}, también si la última lectura falló. */
    public void refrescar(String boardId, String token) {
        pedir(boardId, token, true);
    }

    private void pedir(String boardId, String token, boolean esperarTrasFallo) {
        synchronized (this) {
            if (!Objects.equals(this.boardId, boardId) || sessionHash != token.hashCode()) {
                this.boardId = boardId;
                this.sessionHash = token.hashCode();
                state = State.EMPTY;
            }
            // Con cambios en cola no hace falta: se relee al acabar el último.
            if (state.cargando() || pendientes > 0) return;
            boolean leido = state.tablero() != null && state.problema() == null;
            boolean fallo = state.problema() != null;
            if ((leido || fallo && esperarTrasFallo) && clock.getAsLong() - intento < FRESH_MS) return;
            state = new State(state.tablero(), state.actualizado(), state.problema(), true);
        }
        executor.execute(() -> load(boardId, token));
    }

    private void load(String boardId, String token) {
        Tablero result = null;
        TrelloException error = null;
        int antes;
        synchronized (this) { antes = cambios; }
        try {
            result = fetcher.fetch(boardId, token);
        } catch (TrelloException e) {
            error = e;
        } catch (RuntimeException e) {
            error = new TrelloException(TrelloException.Kind.FALLO, e.getClass().getSimpleName());
        }
        synchronized (this) {
            if (!Objects.equals(this.boardId, boardId) || sessionHash != token.hashCode()) return;
            intento = clock.getAsLong();
            if (pendientes > 0 || antes != cambios) {
                // Hubo cambios desde que empezó: esta lectura puede no tenerlos; se relee al acabar el último.
                state = new State(state.tablero(), state.actualizado(), state.problema(), false);
                return;
            }
            if (error == null) {
                state = new State(result, clock.getAsLong(), null, false);
            } else if (error.kind() == TrelloException.Kind.FALLO) {
                state = new State(state.tablero(), state.actualizado(), error.kind(), false);
            } else {
                state = new State(null, 0, error.kind(), false);
            }
        }
    }
}
