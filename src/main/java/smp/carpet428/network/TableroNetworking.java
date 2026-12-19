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
import net.minecraft.server.permissions.Permissions;
import org.jetbrains.annotations.Nullable;
import smp.carpet428.Carpet428;
import smp.carpet428.Settings428;
import smp.carpet428.config.Carpet428Config;
import smp.carpet428.tablero.Cambio;
import smp.carpet428.tablero.CambioJson;
import smp.carpet428.tablero.TableroServicio;
import smp.carpet428.tablero.TrelloException;
import smp.carpet428.tablero.TrelloHttp;
import smp.carpet428.tablero.Vinculos;

/**
 * El Tablero por la red (ADR 0003): el servidor lo lee y lo cambia con la Cuenta del servidor y los
 * clientes solo ven lo que les manda. El token nunca sale de aquí ni va a los logs; los logs llevan el nick.
 */
public final class TableroNetworking {
    private static final Gson GSON = new Gson();
    /** Cambios sin contestar por jugador: más que esto es abuso, no uso normal. */
    private static final int MAX_PENDIENTES = 20;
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

        @Override
        public void apply(Cambio cambio) throws TrelloException {
            http().apply(cambio, Carpet428Config.getTrelloToken());
        }

        @Override
        public String idBoard(String tipo, String id) throws TrelloException {
            return http().idBoard(tipo, id, Carpet428Config.getTrelloToken());
        }
    }, HILO, System::currentTimeMillis);
    private static final Map<UUID, AtomicInteger> PENDIENTES = new ConcurrentHashMap<>();
    private static final Map<UUID, AtomicInteger> LECTURAS = new ConcurrentHashMap<>();
    /** Sube con cada petición de Vínculo de un jugador: una respuesta vieja de Trello no pisa una más nueva. */
    private static final Map<UUID, Integer> VINCULO_SEQ = new ConcurrentHashMap<>();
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

    /** Si este jugador puede cambiar el Tablero según la regla tableroCambios. */
    public static boolean puedeCambiar(ServerPlayer player) {
        if (!Settings428.tablero || !Carpet428Config.tableroListo()) return false;
        return switch (Settings428.tableroCambios) {
            case "all" -> true;
            case "op" -> esOp(player);
            default -> false;
        };
    }

    private static boolean esOp(ServerPlayer player) {
        return player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
    }

    public static void registerPayloads() {
        PayloadTypeRegistry.serverboundPlay().register(TableroPedirPayload.ID, TableroPedirPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(TableroCambioPayload.ID, TableroCambioPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(TableroVincularPayload.ID, TableroVincularPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(TableroDatosPayload.ID, TableroDatosPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(TableroHechoPayload.ID, TableroHechoPayload.CODEC);

        ServerPlayNetworking.registerGlobalReceiver(TableroPedirPayload.ID, (payload, context) -> context.server().execute(() ->
            pedir(context.server(), context.player(), payload.req())));

        ServerPlayNetworking.registerGlobalReceiver(TableroCambioPayload.ID, (payload, context) -> context.server().execute(() -> {
            ServerPlayer player = context.player();
            MinecraftServer server = context.server();
            int req = payload.req();
            if (!puedeCambiar(player)) {
                ServerPlayNetworking.send(player, new TableroHechoPayload(req, TrelloException.Kind.RECHAZADO.name()));
                return;
            }
            UUID uuid = player.getUUID();
            AtomicInteger pendientes = PENDIENTES.computeIfAbsent(uuid, u -> new AtomicInteger());
            if (pendientes.incrementAndGet() > MAX_PENDIENTES) {
                pendientes.decrementAndGet();
                ServerPlayNetworking.send(player, new TableroHechoPayload(req, TrelloException.Kind.FALLO.name()));
                return;
            }
            String nick = player.getGameProfile().name();
            String json;
            try {
                json = payload.json();
            } catch (java.io.IOException e) {
                pendientes.decrementAndGet();
                ServerPlayNetworking.send(player, new TableroHechoPayload(req, TrelloException.Kind.RECHAZADO.name()));
                return;
            }
            SERVICIO.cambiar(Carpet428Config.getTableroBoardId(), json, nick).whenComplete((cambio, error) -> {
                pendientes.decrementAndGet();
                String kind = "";
                if (error instanceof TrelloException e) {
                    kind = e.kind().name();
                    Carpet428.LOGGER.warn("[Tablero] Trello no aceptó un cambio de {}: {}", nick, e.getMessage());
                } else if (error instanceof IllegalArgumentException e) {
                    kind = TrelloException.Kind.RECHAZADO.name();
                    Carpet428.LOGGER.warn("[Tablero] Cambio no válido de {}: {}", nick, e.getMessage());
                } else if (error != null) {
                    kind = TrelloException.Kind.FALLO.name();
                    Carpet428.LOGGER.warn("[Tablero] Cambio de {} falló", nick, error);
                } else {
                    Carpet428.LOGGER.info("[Tablero] {}: {}", nick, CambioJson.describir(cambio));
                }
                String k = kind;
                server.execute(() -> {
                    ServerPlayer p = server.getPlayerList().getPlayer(uuid);
                    if (p != null) ServerPlayNetworking.send(p, new TableroHechoPayload(req, k));
                });
            });
        }));

        // Vincular: solo un OP, y solo con un miembro de este Tablero.
        ServerPlayNetworking.registerGlobalReceiver(TableroVincularPayload.ID, (payload, context) -> context.server().execute(() -> {
            ServerPlayer player = context.player();
            MinecraftServer server = context.server();
            UUID op = player.getUUID();
            int req = payload.req();
            if (!esOp(player) || !Settings428.tablero || !Carpet428Config.tableroListo()) {
                ServerPlayNetworking.send(player, new TableroHechoPayload(req, TrelloException.Kind.RECHAZADO.name()));
                return;
            }
            UUID jugador = payload.jugador();
            String miembro = payload.miembro();
            ServerPlayer objetivo = server.getPlayerList().getPlayer(jugador);
            Vinculos.Vinculo antes = vinculos().de(jugador);
            String nombre = objetivo != null ? objetivo.getGameProfile().name() : antes != null ? antes.nombre() : "";
            // Solo se vincula a quien está conectado; desvincular vale también para quien no está.
            if (nombre.isEmpty() || (!miembro.isEmpty() && objetivo == null)) {
                ServerPlayNetworking.send(player, new TableroHechoPayload(req, TrelloException.Kind.RECHAZADO.name()));
                return;
            }
            String quien = player.getGameProfile().name();
            int seq = VINCULO_SEQ.merge(jugador, 1, Integer::sum);
            if (miembro.isEmpty()) {
                responder(server, op, req, poner(jugador, nombre, "", quien));
                return;
            }
            SERVICIO.leer(Carpet428Config.getTableroBoardId()).whenComplete((lectura, error) -> server.execute(() -> {
                if (VINCULO_SEQ.getOrDefault(jugador, 0) != seq) {
                    // Mientras se leía Trello llegó otra petición para este jugador: manda la última.
                    responder(server, op, req, TrelloException.Kind.FALLO.name());
                } else if (error != null) {
                    responder(server, op, req, error instanceof TrelloException e ? e.kind().name() : TrelloException.Kind.FALLO.name());
                } else if (lectura.tablero().miembros().stream().noneMatch(m -> m.id().equals(miembro))) {
                    responder(server, op, req, TrelloException.Kind.RECHAZADO.name());
                } else {
                    responder(server, op, req, poner(jugador, nombre, miembro, quien));
                }
            }));
        }));
    }

    /** Guarda el Vínculo y da "" si se guardó, o el fallo para el OP. */
    private static String poner(UUID jugador, String nombre, String miembro, String quien) {
        if (!vinculos().poner(jugador, nombre, miembro)) return TrelloException.Kind.FALLO.name();
        if (miembro.isEmpty()) Carpet428.LOGGER.info("[Tablero] {} desvinculó a {}", quien, nombre);
        else Carpet428.LOGGER.info("[Tablero] {} vinculó a {} con un miembro de Trello", quien, nombre);
        return "";
    }

    private static void responder(MinecraftServer server, UUID uuid, int req, String error) {
        ServerPlayer p = server.getPlayerList().getPlayer(uuid);
        if (p != null) ServerPlayNetworking.send(p, new TableroHechoPayload(req, error));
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
        PENDIENTES.clear();
        LECTURAS.clear();
        VINCULO_SEQ.clear();
        SERVICIO.olvidar();
    }
}
