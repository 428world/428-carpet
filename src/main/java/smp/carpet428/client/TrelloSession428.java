package smp.carpet428.client;

import com.google.gson.Gson;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.loader.api.FabricLoader;
import org.jetbrains.annotations.Nullable;
import smp.carpet428.tablero.TableroCache;
import smp.carpet428.tablero.TrelloHttp;

/**
 * La Sesión de Trello de este jugador: su token, guardado solo en este PC
 * (config/carpet428/trello.json), uno por API key. Nunca se manda al servidor ni se escribe en logs.
 * Los tokens de antes de la escritura solo tienen permiso de lectura: no están en {@code escritura}.
 */
public final class TrelloSession428 {
    private static final Gson GSON = new Gson();
    private static final Path CFG = FabricLoader.getInstance().getConfigDir().resolve("carpet428/trello.json");

    private static @Nullable Map<String, String> tokens;
    private static final Set<String> escritura = new HashSet<>();
    /** Un solo hilo para los cambios: llegan a Trello en el orden en que se hicieron. */
    private static final ExecutorService WRITER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "428-trello-escritura");
        t.setDaemon(true);
        return t;
    });
    private static @Nullable String cacheKey;
    private static @Nullable TableroCache cache;

    private TrelloSession428() {}

    private static final class Data {
        Map<String, String> tokens = new HashMap<>();
        /** API keys cuyo token se pidió con permiso de escritura. */
        Set<String> escritura = new HashSet<>();
    }

    private static Map<String, String> tokens() {
        if (tokens == null) {
            tokens = new HashMap<>();
            try {
                if (Files.exists(CFG)) {
                    Data d = GSON.fromJson(Files.readString(CFG), Data.class);
                    if (d != null && d.tokens != null) tokens.putAll(d.tokens);
                    if (d != null && d.escritura != null) escritura.addAll(d.escritura);
                }
            } catch (Exception ignored) { }
        }
        return tokens;
    }

    private static void save() {
        try {
            Data d = new Data();
            d.tokens = new HashMap<>(tokens());
            d.escritura = new HashSet<>(escritura);
            d.escritura.retainAll(d.tokens.keySet());
            Files.createDirectories(CFG.getParent());
            Files.writeString(CFG, GSON.toJson(d));
        } catch (Exception ignored) { }
    }

    public static @Nullable String token(String apiKey) {
        return apiKey.isEmpty() ? null : tokens().get(apiKey);
    }

    /** Si la sesión puede cambiar el Tablero (se inició con permiso de escritura). */
    public static boolean canWrite(String apiKey) {
        return token(apiKey) != null && escritura.contains(apiKey);
    }

    /** Guarda el token nuevo (con permiso de lectura y escritura); el anterior, si lo había, se anula en Trello. */
    public static void setToken(String apiKey, String token) {
        String old = tokens().put(apiKey, token);
        escritura.add(apiKey);
        save();
        cache(apiKey).clear();
        if (old != null && !old.equals(token)) CompletableFuture.runAsync(() -> new TrelloHttp(apiKey).revoke(old));
    }

    /** "Cerrar sesión": lo borra de este PC y lo anula en Trello. */
    public static void logout(String apiKey) {
        String token = tokens().remove(apiKey);
        escritura.remove(apiKey);
        save();
        cache(apiKey).clear();
        if (token != null) CompletableFuture.runAsync(() -> new TrelloHttp(apiKey).revoke(token));
    }

    /** El token ya no vale (Trello dio 401): se olvida y vuelve el botón de iniciar sesión. */
    public static void forget(String apiKey) {
        tokens().remove(apiKey);
        escritura.remove(apiKey);
        save();
    }

    /** La copia del Tablero, ligada a la API key del servidor actual. */
    public static TableroCache cache(String apiKey) {
        if (cache == null || !apiKey.equals(cacheKey)) {
            cacheKey = apiKey;
            TrelloHttp http = new TrelloHttp(apiKey);
            cache = new TableroCache(http, r -> CompletableFuture.runAsync(r), WRITER, System::currentTimeMillis);
        }
        return cache;
    }

    /** Al salir de un servidor se olvida la copia del Tablero (el token se queda en el PC). */
    public static void clearCache() {
        if (cache != null) cache.clear();
    }
}
