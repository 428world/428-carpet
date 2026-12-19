package smp.carpet428.tablero;

import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.LongSupplier;
import org.jetbrains.annotations.Nullable;

/**
 * El Tablero en el servidor (ADR 0004): lo lee con la Cuenta del servidor para quien no ha iniciado
 * sesión en Trello. Todo pasa en un solo hilo, así que las lecturas no se pisan. Aunque lo pidan muchos
 * jugadores a la vez, Trello se lee como mucho una vez cada {@link #FRESCO_MS}.
 */
public final class TableroServicio {
    /** Menos que lo que esperan los clientes entre lecturas (10 s), para que no reciban una copia ya vieja. */
    public static final long FRESCO_MS = 5_000;
    /** Tras un fallo al leer, se contesta con ese fallo este rato sin volver a preguntar a Trello. */
    public static final long FALLO_MS = 5_000;

    /** Habla con Trello; se llama siempre en el hilo del servicio. */
    public interface Trello {
        String fetchRaw(String boardId) throws TrelloException;
    }

    /** Una lectura del Tablero: la respuesta de Trello tal cual (para los clientes) y ya leída (para validar). */
    public record Lectura(String raw, Tablero tablero, String id, long cuando) {}

    private final Trello trello;
    private final Executor hilo;
    private final LongSupplier clock;
    private @Nullable Lectura ultima;
    private String ultimaDe = "";
    private @Nullable TrelloException fallo;
    private long falloCuando;

    public TableroServicio(Trello trello, Executor hilo, LongSupplier clock) {
        this.trello = trello;
        this.hilo = hilo;
        this.clock = clock;
    }

    /** El Tablero {@code boardId}: la copia si es reciente, si no se lee de Trello. */
    public CompletableFuture<Lectura> leer(String boardId) {
        CompletableFuture<Lectura> out = new CompletableFuture<>();
        hilo.execute(() -> {
            try {
                out.complete(leerAqui(boardId));
            } catch (TrelloException e) {
                out.completeExceptionally(e);
            } catch (RuntimeException e) {
                out.completeExceptionally(new TrelloException(TrelloException.Kind.FALLO, e.getClass().getSimpleName()));
            }
        });
        return out;
    }

    /** Olvida la copia (al cambiar de Tablero o de config). */
    public synchronized void olvidar() {
        ultima = null;
        ultimaDe = "";
        fallo = null;
    }

    private Lectura leerAqui(String boardId) throws TrelloException {
        synchronized (this) {
            long ahora = clock.getAsLong();
            if (Objects.equals(ultimaDe, boardId)) {
                if (ultima != null && ahora - ultima.cuando() < FRESCO_MS) return ultima;
                // Si Trello acaba de fallar (o limita con un 429), no se le insiste por cada jugador.
                if (fallo != null && ahora - falloCuando < FALLO_MS) throw fallo;
            }
        }
        try {
            String raw = trello.fetchRaw(boardId);
            Tablero t;
            String id;
            try {
                t = TableroParser.parse(raw);
                id = com.google.gson.JsonParser.parseString(raw).getAsJsonObject().get("id").getAsString();
            } catch (RuntimeException e) {
                throw new TrelloException(TrelloException.Kind.FALLO, "respuesta no esperada de Trello");
            }
            Lectura l = new Lectura(raw, t, id, clock.getAsLong());
            synchronized (this) {
                ultima = l;
                ultimaDe = boardId;
                fallo = null;
            }
            return l;
        } catch (TrelloException e) {
            synchronized (this) {
                ultima = null;
                ultimaDe = boardId;
                fallo = e;
                falloCuando = clock.getAsLong();
            }
            throw e;
        }
    }
}
