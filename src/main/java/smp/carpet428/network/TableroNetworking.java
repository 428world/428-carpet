package smp.carpet428.network;

import com.google.gson.Gson;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.GZIPOutputStream;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;
import smp.carpet428.Carpet428;
import smp.carpet428.Settings428;
import smp.carpet428.config.Carpet428Config;
import smp.carpet428.tablero.TableroServicio;
import smp.carpet428.tablero.TrelloException;
import smp.carpet428.tablero.TrelloHttp;
import smp.carpet428.tablero.Vinculos;

/**
 * El Tablero por la red (ADR 0004): el servidor lo lee con la Cuenta del servidor y se lo manda, solo
 * para verlo, a quien no ha iniciado sesión en Trello. Los cambios no pasan por aquí: los hace cada
 * jugador desde su PC con su cuenta. El token del servidor nunca sale de aquí ni va a los logs.
 */
public final class TableroNetworking {
    private static final Gson GSON = new Gson();
    /** Lecturas sin contestar por jugador: la pantalla pide una cada vez, así que con pocas basta. */
    private static final int MAX_LECTURAS = 3;

    private static final ExecutorService HILO = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "428-trello");
        t.setDaemon(true);
        return t;
    });
    private static volatile @Nullable TrelloHttp http;
    private static volatile String httpKey = "";
    private static final TableroServicio SERVICIO = new TableroServicio(new TableroServicio.Trello() {
        @Override
        public String fetchRaw(String boardId) throws TrelloException {
            return http().fetchRaw(boardId, Carpet428Config.getTrelloToken());
        }
    }, HILO, System::currentTimeMillis);
    private static final Map<UUID, AtomicInteger> LECTURAS = new ConcurrentHashMap<>();
    /** Cuándo cambió por última vez el Vínculo de cada jugador: cada cambio escribe en disco, así que se espacian. */
    private static final Map<UUID, Long> VINCULADO = new ConcurrentHashMap<>();
    private static final long VINCULAR_CADA_MS = 5_000;
    private static @Nullable Vinculos vinculos;
    /** El último fallo de lectura escrito en el log, hasta que se vuelve a leer bien. */
    private static volatile TrelloException.@Nullable Kind avisado;

    private TableroNetworking() {}

    private static TrelloHttp http() {
        String key = Carpet428Config.getTrelloApiKey();
        TrelloHttp h = http;
        if (h == null || !key.equals(httpKey)) {
            h = new TrelloHttp(key);
            http = h;
            httpKey = key;
        }
        return h;
    }

    public static void load() {
        vinculos = new Vinculos(FabricLoader.getInstance().getConfigDir().resolve("carpet428/tablero-vinculos.json"));
        SERVICIO.olvidar();
    }

    private static Vinculos vinculos() {
        if (vinculos == null) load();
        return vinculos;
    }

    public static void registerPayloads() {
        PayloadTypeRegistry.serverboundPlay().register(TableroPedirPayload.ID, TableroPedirPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(TableroVinculosPedirPayload.ID, TableroVinculosPedirPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(TableroDatosPayload.ID, TableroDatosPayload.CODEC);

        ServerPlayNetworking.registerGlobalReceiver(TableroPedirPayload.ID, (payload, context) -> context.server().execute(() ->
            pedir(context.server(), context.player(), payload.req())));

        // Quien ha iniciado sesión lee Trello desde su PC: aquí pide los Vínculos y queda vinculado él mismo.
        ServerPlayNetworking.registerGlobalReceiver(TableroVinculosPedirPayload.ID, (payload, context) -> context.server().execute(() -> {
            if (!Settings428.tablero) return;
            vincular(context.player(), payload.miembro());
            enviar(context.server(), context.player().getUUID(), payload.req(), "", new byte[0]);
        }));
    }

    /**
     * Cada jugador solo se vincula a sí mismo. El miembro lo dice su cliente y no se puede comprobar sin su
     * token, pero solo decide qué cara y qué nick salen en las Tarjetas.
     */
    private static void vincular(ServerPlayer player, String miembro) {
        UUID uuid = player.getUUID();
        long ahora = System.currentTimeMillis();
        Long antes = VINCULADO.get(uuid);
        if (antes != null && ahora - antes < VINCULAR_CADA_MS) return;
        String nombre = player.getGameProfile().name();
        if (!vinculos().vincular(uuid, nombre, miembro)) return;
        VINCULADO.put(uuid, ahora);
        Carpet428.LOGGER.info("[Tablero] {} ha quedado vinculado con su miembro de Trello", nombre);
    }

    /** Lee el Tablero (o su copia reciente) y se lo manda al jugador. */
    private static void pedir(MinecraftServer server, ServerPlayer player, int req) {
        UUID uuid = player.getUUID();
        if (!Settings428.tablero || !Carpet428Config.tableroListo()) {
            enviar(server, uuid, req, TrelloException.Kind.SIN_ACCESO.name(), new byte[0]);
            return;
        }
        // Las lecturas de todos comparten la copia del servicio, pero se limita cuántas espera cada uno.
        AtomicInteger lecturas = LECTURAS.computeIfAbsent(uuid, u -> new AtomicInteger());
        if (lecturas.incrementAndGet() > MAX_LECTURAS) {
            lecturas.decrementAndGet();
            enviar(server, uuid, req, TrelloException.Kind.FALLO.name(), new byte[0]);
            return;
        }
        SERVICIO.leer(Carpet428Config.getTableroBoardId()).whenComplete((l, e) -> lecturas.decrementAndGet()).whenCompleteAsync((lectura, error) -> {
            if (error != null) {
                String kind = error instanceof TrelloException e ? e.kind().name() : TrelloException.Kind.FALLO.name();
                // Los clientes releen cada 10 s: el mismo aviso solo se escribe una vez.
                if (error instanceof TrelloException e && e.kind() != TrelloException.Kind.FALLO && avisado != e.kind()) {
                    avisado = e.kind();
                    Carpet428.LOGGER.warn("[Tablero] No se pudo leer el Tablero: {}", e.getMessage());
                }
                enviar(server, uuid, req, kind, new byte[0]);
                return;
            }
            avisado = null;
            byte[] gz = gzip(lectura.raw());
            if (gz.length > TableroDatosPayload.MAX_BYTES) {
                Carpet428.LOGGER.warn("[Tablero] El Tablero ocupa demasiado para mandarlo ({} bytes comprimido)", gz.length);
                enviar(server, uuid, req, TrelloException.Kind.FALLO.name(), new byte[0]);
                return;
            }
            enviar(server, uuid, req, "", gz);
        }, HILO);
    }

    private static void enviar(MinecraftServer server, UUID uuid, int req, String error, byte[] tablero) {
        server.execute(() -> {
            ServerPlayer p = server.getPlayerList().getPlayer(uuid);
            if (p == null) return;
            Vinculos.Vinculo yo = vinculos().de(uuid);
            ServerPlayNetworking.send(p, new TableroDatosPayload(req, error, tablero, yo == null ? "" : yo.trello(), vinculosJson()));
        });
    }

    /** Los Vínculos para el cliente: uuid, nick y miembro de Trello. */
    private static String vinculosJson() {
        List<Map<String, String>> out = new ArrayList<>();
        vinculos().todos().forEach((u, v) -> out.add(Map.of("uuid", u.toString(), "nombre", v.nombre(), "trello", v.trello())));
        String json = GSON.toJson(out);
        if (json.length() <= TableroDatosPayload.MAX_VINCULOS) return json;
        Carpet428.LOGGER.warn("[Tablero] Hay demasiados Vínculos para mandarlos ({} caracteres)", json.length());
        return "[]";
    }

    private static byte[] gzip(String s) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (GZIPOutputStream gz = new GZIPOutputStream(bytes)) {
            gz.write(s.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return bytes.toByteArray();
    }

    public static void onServerStopping() {
        LECTURAS.clear();
        VINCULADO.clear();
        SERVICIO.olvidar();
    }
}
