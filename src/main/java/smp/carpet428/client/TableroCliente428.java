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
import org.jetbrains.annotations.Nullable;
import smp.carpet428.network.TableroDatosPayload;
import smp.carpet428.network.TableroPedirPayload;
import smp.carpet428.network.TableroVinculosPedirPayload;
import smp.carpet428.tablero.Cambio;
import smp.carpet428.tablero.Tablero;
import smp.carpet428.tablero.TableroCache;
import smp.carpet428.tablero.TableroParser;
import smp.carpet428.tablero.TrelloException;
import smp.carpet428.tablero.TrelloHttp;

/**
 * El Tablero en este cliente (ADR 0004). Con sesión de Trello se lee y se cambia directamente en Trello
 * con la cuenta del jugador. Sin sesión, o si su cuenta no entra en el Tablero, se pide al servidor, que
 * lo lee con la Cuenta del servidor, y solo se puede mirar. La {@link TableroCache} da los cambios
 * optimistas: se ven al momento y se deshacen si Trello no los acepta.
 */
public final class TableroCliente428 {
    /** Sube cada vez que se sale de un servidor: una lectura de la conexión anterior no se enseña en la siguiente. */
    private static final AtomicInteger CONEXION = new AtomicInteger();
    private static final Gson GSON = new Gson();
    private static final long ESPERA_S = 30;

    public record Vinculo(String uuid, String nombre, String trello) {}

    private static final AtomicInteger REQ = new AtomicInteger();
    private static final Map<Integer, CompletableFuture<TableroDatosPayload>> DATOS = new ConcurrentHashMap<>();
    private static final ExecutorService LECTOR = hilo("428-tablero-lectura");
    /** Un solo hilo para los cambios: llegan a Trello en el orden en que se hicieron. */
    private static final ExecutorService WRITER = hilo("428-tablero-escritura");
    private static final TableroCache CACHE = new TableroCache(new TableroCache.Fetcher() {
        @Override
        public Tablero fetch(String boardId, String sesion) throws TrelloException {
            Sesion s = Sesion.de(sesion);
            if (s.conexion() != CONEXION.get()) throw new TrelloException(TrelloException.Kind.FALLO, "de una conexión anterior");
            if (s.token().isEmpty()) return leer();
            try {
                Tablero t = http(s.key()).fetch(boardId, s.token());
                sinAcceso = false;
                pedirVinculos(t.yo());
                return t;
            } catch (TrelloException e) {
                // Con la sesión olvidada cambia sesion() y la pantalla lo vuelve a pedir, ya al servidor.
                if (e.kind() == TrelloException.Kind.SESION_INVALIDA) TrelloSession428.forget(s.key(), s.token());
                if (e.kind() != TrelloException.Kind.SIN_ACCESO) throw e;
                sinAcceso = true;
                try {
                    return leer();
                } catch (TrelloException delServidor) {
                    throw e;
                }
            }
        }

        // Va directo a Trello: lo que quede en cola al salir del servidor también se guarda.
        @Override
        public void apply(Cambio cambio, String sesion) throws TrelloException {
            Sesion s = Sesion.de(sesion);
            if (s.token().isEmpty()) throw new TrelloException(TrelloException.Kind.SIN_ACCESO, "sin sesión de Trello");
            try {
                http(s.key()).apply(cambio, s.token());
            } catch (TrelloException e) {
                if (e.kind() == TrelloException.Kind.SESION_INVALIDA) TrelloSession428.forget(s.key(), s.token());
                throw e;
            }
        }
    }, LECTOR, WRITER, System::currentTimeMillis);

    private static volatile @Nullable Http http;
    /** La cuenta del jugador no entra en este Tablero: se enseña el que lee el servidor, sin poder cambiarlo. */
    private static volatile boolean sinAcceso;
    private static volatile List<Vinculo> vinculos = List.of();

    private TableroCliente428() {}

    private record Http(String key, TrelloHttp trello) {}

    /** Lo que la caché usa como "token". Lleva el token dentro: no se escribe en ningún sitio. */
    private record Sesion(int conexion, String key, String token) {
        static Sesion de(String s) {
            String[] p = s.split("\\|", 3);
            return new Sesion(Integer.parseInt(p[0]), p[1], p[2]);
        }

        @Override public String toString() { return "Sesion[" + conexion + "]"; }
    }

    private static TrelloHttp http(String key) {
        Http h = http;
        if (h == null || !h.key().equals(key)) http = h = new Http(key, new TrelloHttp(key));
        return h.trello();
    }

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
    }

    public static TableroCache cache() { return CACHE; }

    /**
     * Identifica con qué se lee el Tablero: la conexión al servidor y, si la hay, la sesión de Trello.
     * Al iniciar o cerrar sesión, o cambiar de servidor, es otra y la copia se vuelve a pedir.
     */
    public static String sesion(String apiKey) {
        return CONEXION.get() + "|" + apiKey + "|" + TrelloSession428.token(apiKey);
    }

    /** Hay sesión, pero su cuenta no entra en este Tablero. */
    public static boolean sinAcceso() { return sinAcceso; }

    public static List<Vinculo> vinculos() { return vinculos; }

    /** Al salir de un servidor: se olvida la copia y lo que quedaba por contestar. */
    public static void clear() {
        CONEXION.incrementAndGet();
        CACHE.clear();
        sinAcceso = false;
        vinculos = List.of();
        DATOS.values().forEach(f -> f.cancel(false));
        DATOS.clear();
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

    /** Pide los Vínculos (caras y nicks) y dice quién es este jugador en Trello, para quedar vinculado. Llegan cuando lleguen y, si fallan, se quedan los de antes. */
    private static void pedirVinculos(String yo) {
        int req = nuevoReq();
        CompletableFuture<TableroDatosPayload> f = new CompletableFuture<>();
        DATOS.put(req, f);
        f.orTimeout(ESPERA_S, TimeUnit.SECONDS).whenComplete((p, e) -> {
            DATOS.remove(req);
            if (p != null && p.error().isEmpty()) guardarVinculos(p);
        });
        net.minecraft.client.Minecraft.getInstance().execute(() -> {
            if (ClientPlayNetworking.canSend(TableroVinculosPedirPayload.ID)) ClientPlayNetworking.send(new TableroVinculosPedirPayload(req, yo));
            else f.cancel(false);
        });
    }

    private static void guardarVinculos(TableroDatosPayload p) {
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
