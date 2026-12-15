package smp.carpet428.tablero;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Los Vínculos: qué miembro de Trello es cada jugador, por UUID. Los pone un OP desde el juego y se
 * guardan en config/carpet428/tablero-vinculos.json del servidor.
 */
public final class Vinculos {
    private static final Logger LOG = LoggerFactory.getLogger("carpet428");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /** {@code nombre} es el nick con el que se vinculó, para enseñarlo aunque el jugador no esté. */
    public record Vinculo(String nombre, String trello) {}

    private final Path file;
    private final Map<UUID, Vinculo> vinculos = new LinkedHashMap<>();

    public Vinculos(Path file) {
        this.file = file;
        load();
    }

    public synchronized @Nullable Vinculo de(UUID jugador) { return vinculos.get(jugador); }

    public synchronized Map<UUID, Vinculo> todos() { return Map.copyOf(vinculos); }

    /**
     * Vincula al jugador con un miembro de Trello, o lo desvincula con {@code trello} vacío. Da false si
     * no se pudo guardar; entonces todo queda como estaba.
     */
    public synchronized boolean poner(UUID jugador, String nombre, String trello) {
        Vinculo antes = trello.isEmpty() ? vinculos.remove(jugador) : vinculos.put(jugador, new Vinculo(nombre, trello));
        if (save()) return true;
        if (antes == null) vinculos.remove(jugador);
        else vinculos.put(jugador, antes);
        return false;
    }

    private void load() {
        if (Files.notExists(file)) return;
        try {
            Map<String, Vinculo> raw = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), new TypeToken<Map<String, Vinculo>>() {}.getType());
            if (raw == null) return;
            raw.forEach((k, v) -> {
                try {
                    if (v != null && v.trello() != null && v.trello().matches("[A-Za-z0-9]+"))
                        vinculos.put(UUID.fromString(k), new Vinculo(v.nombre() == null ? "" : v.nombre(), v.trello()));
                } catch (IllegalArgumentException ignored) { }
            });
        } catch (IOException | RuntimeException e) {
            LOG.error("No se pudieron leer los Vínculos del Tablero de {}", file, e);
        }
    }

    private boolean save() {
        Map<String, Vinculo> raw = new LinkedHashMap<>();
        vinculos.forEach((k, v) -> raw.put(k.toString(), v));
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(raw), StandardCharsets.UTF_8);
            return true;
        } catch (IOException e) {
            LOG.error("No se pudieron guardar los Vínculos del Tablero en {}", file, e);
            return false;
        }
    }
}
