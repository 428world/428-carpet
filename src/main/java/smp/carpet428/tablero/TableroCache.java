package smp.carpet428.tablero;

import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import org.jetbrains.annotations.Nullable;

/**
 * La copia del Tablero de este cliente. Al abrir la Sección, si la copia tiene más de 60 s
 * se pide otra en segundo plano y mientras tanto se enseña la vieja. Los cambios del jugador se
 * enseñan al momento, se mandan a Trello de uno en uno y luego se vuelve a leer el Tablero.
 */
public final class TableroCache {
    public static final long FRESH_MS = 60_000;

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

    /** Al abrir la Sección: pide el Tablero si la copia no vale. */
    public void open(String boardId, String token) {
        synchronized (this) {
            if (!Objects.equals(this.boardId, boardId) || sessionHash != token.hashCode()) {
                this.boardId = boardId;
                this.sessionHash = token.hashCode();
                state = State.EMPTY;
            }
            if (state.cargando()) return;
            boolean fresh = state.tablero() != null && state.problema() == null
                && clock.getAsLong() - state.actualizado() < FRESH_MS;
            if (fresh) return;
            state = new State(state.tablero(), state.actualizado(), state.problema(), true);
        }
        executor.execute(() -> load(boardId, token));
    }

    private void load(String boardId, String token) {
        Tablero result = null;
        TrelloException error = null;
        try {
            result = fetcher.fetch(boardId, token);
        } catch (TrelloException e) {
            error = e;
        } catch (RuntimeException e) {
            error = new TrelloException(TrelloException.Kind.FALLO, e.getClass().getSimpleName());
        }
        synchronized (this) {
            if (!Objects.equals(this.boardId, boardId) || sessionHash != token.hashCode()) return;
            if (pendientes > 0) {
                // Hay cambios sin confirmar: esta lectura no los tiene; ya se releerá al acabar.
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
