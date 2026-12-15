package smp.carpet428.client;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.GZIPInputStream;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import smp.carpet428.network.TableroCambioPayload;
import smp.carpet428.network.TableroDatosPayload;
import smp.carpet428.network.TableroHechoPayload;
import smp.carpet428.network.TableroPedirPayload;
import smp.carpet428.network.TableroVincularPayload;
import smp.carpet428.tablero.Cambio;
import smp.carpet428.tablero.CambioJson;
import smp.carpet428.tablero.Tablero;
import smp.carpet428.tablero.TableroCache;
import smp.carpet428.tablero.TableroParser;
import smp.carpet428.tablero.TrelloException;

/**
 * El Tablero en este cliente (ADR 0003): lo pide al servidor y le manda los cambios, que el servidor
 * hace en Trello con la Cuenta del servidor. Aquí no hay tokens. La {@link TableroCache} sigue dando
 * los cambios optimistas: se ven al momento y se deshacen si el servidor no los acepta.
 */
public final class TableroCliente428 {
    /** Sube cada vez que se sale de un servidor: lo que quedaba en cola de la conexión anterior no se manda. */
    private static final AtomicInteger CONEXION = new AtomicInteger();
    private static final Gson GSON = new Gson();
    private static final long ESPERA_S = 30;

    public record Vinculo(String uuid, String nombre, String trello) {}

    private static final AtomicInteger REQ = new AtomicInteger();
    private static final Map<Integer, CompletableFuture<TableroDatosPayload>> DATOS = new ConcurrentHashMap<>();
    private static final Map<Integer, CompletableFuture<String>> HECHOS = new ConcurrentHashMap<>();
    private static final ExecutorService LECTOR = hilo("428-tablero-lectura");
    /** Un solo hilo para los cambios: llegan al servidor en el orden en que se hicieron. */
    private static final ExecutorService WRITER = hilo("428-tablero-escritura");
    private static final TableroCache CACHE = new TableroCache(new TableroCache.Fetcher() {
        @Override
        public Tablero fetch(String boardId, String token) throws TrelloException {
            vigente(token);
            return leer();
        }

        @Override
        public void apply(Cambio cambio, String token) throws TrelloException {
            vigente(token);
            cambiar(cambio);
        }
    }, LECTOR, WRITER, System::currentTimeMillis);

    private static volatile String yo = "";
    private static volatile List<Vinculo> vinculos = List.of();

    private TableroCliente428() {}

    private static ExecutorService hilo(String nombre) {
        return Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, nombre);
            t.setDaemon(true);
            return t;
        });
    }

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(TableroDatosPayload.ID, (payload, context) -> {
            CompletableFuture<TableroDatosPayload> f = DATOS.remove(payload.req());
            if (f != null) f.complete(payload);
        });
        ClientPlayNetworking.registerGlobalReceiver(TableroHechoPayload.ID, (payload, context) -> {
            CompletableFuture<String> f = HECHOS.remove(payload.req());
            if (f != null) f.complete(payload.error());
        });
    }

    public static TableroCache cache() { return CACHE; }

    /**
     * Lo que la caché usa como "token": no hay token en el cliente, pero separa una conexión de la
     * siguiente para que un cambio hecho en un servidor nunca llegue a otro.
     */
    public static String sesion() { return "servidor-" + CONEXION.get(); }

    private static void vigente(String sesion) throws TrelloException {
        if (!sesion.equals(sesion())) throw new TrelloException(TrelloException.Kind.FALLO, "de una conexión anterior");
    }

    /** Pide al servidor cambiar un Vínculo; da "" si lo hizo, o el motivo si no. */
    public static CompletableFuture<String> vincular(java.util.UUID jugador, String nombre, String miembro) {
        int req = nuevoReq();
        CompletableFuture<String> f = new CompletableFuture<>();
        HECHOS.put(req, f);
        if (!ClientPlayNetworking.canSend(TableroVincularPayload.ID)) {
            HECHOS.remove(req);
            return CompletableFuture.completedFuture(TrelloException.Kind.FALLO.name());
        }
        ClientPlayNetworking.send(new TableroVincularPayload(req, jugador, nombre, miembro));
        return f.completeOnTimeout(TrelloException.Kind.FALLO.name(), ESPERA_S, TimeUnit.SECONDS)
            .exceptionally(e -> TrelloException.Kind.FALLO.name())
            .whenComplete((r, e) -> HECHOS.remove(req));
    }

    /** El miembro de Trello vinculado a este jugador, o "" si no tiene Vínculo. */
    public static String yo() { return yo; }

    public static List<Vinculo> vinculos() { return vinculos; }

    /** Al salir de un servidor: se olvida la copia y lo que quedaba por contestar. */
    public static void clear() {
        CONEXION.incrementAndGet();
        CACHE.clear();
        yo = "";
        vinculos = List.of();
        DATOS.values().forEach(f -> f.cancel(false));
        HECHOS.values().forEach(f -> f.cancel(false));
        DATOS.clear();
        HECHOS.clear();
    }

    private static int nuevoReq() {
        int r = REQ.incrementAndGet();
        if (r <= 0) { REQ.set(1); r = 1; }
        return r;
    }

    private static Tablero leer() throws TrelloException {
        int req = nuevoReq();
        CompletableFuture<TableroDatosPayload> f = new CompletableFuture<>();
        DATOS.put(req, f);
        if (!enviar(new TableroPedirPayload(req))) {
            DATOS.remove(req);
            throw new TrelloException(TrelloException.Kind.FALLO, "sin conexión con el servidor");
        }
        TableroDatosPayload p = esperar(f, () -> DATOS.remove(req));
        if (!p.error().isEmpty()) throw new TrelloException(kind(p.error()), "el servidor no pudo leer el Tablero");
        guardarVinculos(p);
        try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(p.tablero()))) {
            return TableroParser.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8)).withYo(p.yo());
        } catch (IOException | RuntimeException e) {
            throw new TrelloException(TrelloException.Kind.FALLO, "respuesta no esperada del servidor");
        }
    }

    private static void cambiar(Cambio cambio) throws TrelloException {
        byte[] gz = TableroCambioPayload.comprimir(CambioJson.toJson(cambio));
        if (gz.length > TableroCambioPayload.MAX_BYTES) throw new TrelloException(TrelloException.Kind.RECHAZADO, "texto demasiado largo");
        int req = nuevoReq();
        CompletableFuture<String> f = new CompletableFuture<>();
        HECHOS.put(req, f);
        if (!enviar(new TableroCambioPayload(req, gz))) {
            HECHOS.remove(req);
            throw new TrelloException(TrelloException.Kind.FALLO, "sin conexión con el servidor");
        }
        String error = esperar(f, () -> HECHOS.remove(req));
        if (!error.isEmpty()) throw new TrelloException(kind(error), "el servidor no hizo el cambio");
    }

    private static void guardarVinculos(TableroDatosPayload p) {
        yo = p.yo();
        try {
            List<Vinculo> v = GSON.fromJson(p.vinculos(), new TypeToken<List<Vinculo>>() {}.getType());
            vinculos = v == null ? List.of() : List.copyOf(v);
        } catch (RuntimeException e) {
            vinculos = List.of();
        }
    }

    private static boolean enviar(net.minecraft.network.protocol.common.custom.CustomPacketPayload payload) {
        CompletableFuture<Boolean> ok = new CompletableFuture<>();
        net.minecraft.client.Minecraft.getInstance().execute(() -> {
            if (ClientPlayNetworking.canSend(payload.type())) {
                ClientPlayNetworking.send(payload);
                ok.complete(true);
            } else ok.complete(false);
        });
        try {
            return ok.get(ESPERA_S, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (ExecutionException | TimeoutException e) {
            return false;
        }
    }

    private static <T> T esperar(CompletableFuture<T> f, Runnable alFallar) throws TrelloException {
        try {
            return f.get(ESPERA_S, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            alFallar.run();
            throw new TrelloException(TrelloException.Kind.FALLO, "interrumpido");
        } catch (ExecutionException | TimeoutException | java.util.concurrent.CancellationException e) {
            alFallar.run();
            throw new TrelloException(TrelloException.Kind.FALLO, "el servidor no contestó");
        }
    }

    private static TrelloException.Kind kind(String s) {
        try {
            return TrelloException.Kind.valueOf(s);
        } catch (IllegalArgumentException e) {
            return TrelloException.Kind.FALLO;
        }
    }
}
