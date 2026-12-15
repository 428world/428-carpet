package smp.carpet428.tablero;

import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.LongSupplier;
import org.jetbrains.annotations.Nullable;

/**
 * El Tablero en el servidor (ADR 0003): lo lee y lo cambia con la Cuenta del servidor. Todo pasa en un
 * solo hilo, así que los cambios llegan a Trello en orden y las lecturas no se pisan. Aunque lo pidan
 * muchos jugadores a la vez, Trello se lee como mucho una vez cada {@link #FRESCO_MS}.
 */
public final class TableroServicio {
    public static final long FRESCO_MS = 10_000;

    /** Habla con Trello; se llama siempre en el hilo del servicio. */
    public interface Trello {
        String fetchRaw(String boardId) throws TrelloException;

        void apply(Cambio cambio) throws TrelloException;
    }

    /** Una lectura del Tablero: la respuesta de Trello tal cual (para los clientes) y ya leída (para validar). */
    public record Lectura(String raw, Tablero tablero, long cuando) {}

    private final Trello trello;
    private final Executor hilo;
    private final LongSupplier clock;
    private @Nullable Lectura ultima;
    private String ultimaDe = "";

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
                out.complete(leerAqui(boardId, FRESCO_MS));
            } catch (TrelloException e) {
                out.completeExceptionally(e);
            } catch (RuntimeException e) {
                out.completeExceptionally(new TrelloException(TrelloException.Kind.FALLO, e.getClass().getSimpleName()));
            }
        });
        return out;
    }

    /**
     * Rehace y aplica en Trello el cambio que pide {@code nick}. Se valida contra una copia de hace
     * menos de un minuto (si no, se relee), y después la copia se tira para que la siguiente lectura lo tenga.
     * Falla con {@link IllegalArgumentException} si el cambio no es de este Tablero.
     */
    public CompletableFuture<Cambio> cambiar(String boardId, String json, String nick) {
        CompletableFuture<Cambio> out = new CompletableFuture<>();
        hilo.execute(() -> {
            try {
                Lectura l = leerAqui(boardId, 60_000);
                Cambio c = CambioJson.fromJson(json, l.tablero(), nick);
                try {
                    trello.apply(c);
                } finally {
                    synchronized (this) { ultima = null; }
                }
                out.complete(c);
            } catch (TrelloException | IllegalArgumentException e) {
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
    }

    private Lectura leerAqui(String boardId, long fresco) throws TrelloException {
        synchronized (this) {
            if (ultima != null && Objects.equals(ultimaDe, boardId) && clock.getAsLong() - ultima.cuando() < fresco) return ultima;
        }
        String raw = trello.fetchRaw(boardId);
        Tablero t;
        try {
            t = TableroParser.parse(raw);
        } catch (RuntimeException e) {
            throw new TrelloException(TrelloException.Kind.FALLO, "respuesta no esperada de Trello");
        }
        Lectura l = new Lectura(raw, t, clock.getAsLong());
        synchronized (this) {
            ultima = l;
            ultimaDe = boardId;
        }
        return l;
    }
}
