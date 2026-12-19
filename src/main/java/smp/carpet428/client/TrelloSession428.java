package smp.carpet428.client;

import com.google.gson.Gson;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.loader.api.FabricLoader;
import org.jetbrains.annotations.Nullable;
import smp.carpet428.Carpet428;
import smp.carpet428.tablero.TrelloHttp;

/**
 * La Sesión de Trello de este jugador (ADR 0004): su token, guardado solo en este PC
 * (config/carpet428/trello.json), uno por API key. Nunca se manda al servidor de Minecraft ni se escribe en logs.
 * Los tokens de antes de la escritura solo tienen permiso de lectura: no están en {@code escritura} y no
 * cuentan como sesión. Se usa desde el hilo del juego y desde los del Tablero, por eso va sincronizado.
 */
public final class TrelloSession428 {
    private static final Gson GSON = new Gson();
    private static final Path CFG = FabricLoader.getInstance().getConfigDir().resolve("carpet428/trello.json");

    private static @Nullable Data data;

    private TrelloSession428() {}

    private static final class Data {
        Map<String, String> tokens = new HashMap<>();
        /** API keys cuyo token se pidió con permiso de escritura. */
        Set<String> escritura = new HashSet<>();
    }

    private static Data data() {
        if (data == null) {
            Data d = null;
            try {
                if (Files.exists(CFG)) d = GSON.fromJson(Files.readString(CFG), Data.class);
            } catch (Exception e) {
                // Sin el mensaje: un JSON roto podría citar el token.
                Carpet428.LOGGER.warn("[Tablero] No se pudo leer la sesión de Trello guardada ({})", e.getClass().getSimpleName());
            }
            if (d == null) d = new Data();
            if (d.tokens == null) d.tokens = new HashMap<>();
            if (d.escritura == null) d.escritura = new HashSet<>();
            data = d;
        }
        return data;
    }

    private static void save() {
        try {
            Files.createDirectories(CFG.getParent());
            Files.writeString(CFG, GSON.toJson(data()));
        } catch (Exception e) {
            Carpet428.LOGGER.warn("[Tablero] No se pudo guardar la sesión de Trello ({})", e.getClass().getSimpleName());
        }
    }

    /** El token de este jugador para esa API key, o "" si no ha iniciado sesión. */
    public static synchronized String token(String apiKey) {
        if (apiKey.isEmpty() || !data().escritura.contains(apiKey)) return "";
        return data().tokens.getOrDefault(apiKey, "");
    }

    /** Guarda el token nuevo (con permiso de lectura y escritura); el anterior, si lo había, se anula en Trello. */
    public static synchronized void setToken(String apiKey, String token) {
        String old = data().tokens.put(apiKey, token);
        data().escritura.add(apiKey);
        save();
        if (old != null && !old.equals(token)) anular(apiKey, old);
    }

    /** "Cerrar sesión": lo borra de este PC y lo anula en Trello. */
    public static synchronized void logout(String apiKey) {
        String token = data().tokens.remove(apiKey);
        data().escritura.remove(apiKey);
        save();
        if (token != null) anular(apiKey, token);
    }

    /** Ese token ya no vale (Trello dio 401): se olvida, salvo que ya haya otro más nuevo. */
    public static synchronized void forget(String apiKey, String token) {
        if (!data().tokens.remove(apiKey, token)) return;
        data().escritura.remove(apiKey);
        save();
    }

    private static void anular(String apiKey, String token) {
        CompletableFuture.runAsync(() -> new TrelloHttp(apiKey).revoke(token));
    }
}
