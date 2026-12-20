package smp.carpet428.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.annotations.SerializedName;
import net.fabricmc.loader.api.FabricLoader;
import smp.carpet428.Carpet428;
import smp.carpet428.exploration.ExplorationSelectionExporter;
import smp.carpet428.exploration.IdentidadServidor;

import java.io.IOException;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class Carpet428Config {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting()
        .registerTypeAdapter(AllowedGenerationArea.class, (JsonDeserializer<AllowedGenerationArea>)(json, type, context) -> {
            JsonObject obj = json.getAsJsonObject();
            String name = obj.get("name").getAsString();
            String dim = obj.has("dimension") ? obj.get("dimension").getAsString() : "minecraft:overworld";
            if (obj.has("minChunkX")) {
                return new AllowedGenerationArea(name, dim,
                    obj.get("minChunkX").getAsInt(), obj.get("minChunkZ").getAsInt(),
                    obj.get("maxChunkX").getAsInt(), obj.get("maxChunkZ").getAsInt());
            }
            int cx = obj.get("centerX").getAsInt(), cz = obj.get("centerZ").getAsInt(), s = obj.has("size") ? obj.get("size").getAsInt() : 0;
            return AllowedGenerationArea.fromCenter(name, dim, cx, cz, s);
        })
        .create();
    private static Path configPath = FabricLoader.getInstance().getConfigDir().resolve("carpet428.json");

    private static List<AllowedGenerationArea> allowedGenerationAreas = List.of();
    /** Teselas del mapa pedidas a la vez. Antes era 2; un 2 guardado se toma como el valor por defecto viejo y pasa a 8. */
    private static final int DEFAULT_MAP_MAX_REQUESTS = 8;
    private static int mapMaxRequests = DEFAULT_MAP_MAX_REQUESTS;
    /** API key pública de la app de Trello de 428; la pone a mano un admin en este archivo. */
    private static String trelloApiKey = "";
    /** Id del Tablero que enseña la Sección Tablero; lo cambia un OP desde el menú. */
    private static String tableroBoardId = "";
    /** Token de la Cuenta del servidor (ADR 0004): lee el Tablero para quien no inicia sesión. Secreto: lo pone a mano un admin y nunca sale del servidor. */
    private static String trelloToken = "";

    /** De él salen los ids de la Identidad del servidor (ADR 0005). Vacío si en esta sesión no hay identidad. */
    private static volatile String serverIdentitySecret = "";
    /** El archivo existe pero no se pudo leer: no se escribe encima, para no perder el secreto. */
    private static boolean unreadable;

    private Carpet428Config() {
    }

    public static void load() { loadFrom(configPath); }

    static void loadFrom(Path path) {
        configPath = path;
        unreadable = false;
        serverIdentitySecret = "";
        if (Files.notExists(configPath)) {
            allowedGenerationAreas = List.of();
            mapMaxRequests = DEFAULT_MAP_MAX_REQUESTS;
            trelloApiKey = "";
            tableroBoardId = "";
            trelloToken = "";
            createServerIdentity();
            return;
        }

        try {
            String raw = Files.readString(configPath);
            boolean migrated = raw.contains("\"centerX\"");
            ConfigData configData = GSON.fromJson(raw, ConfigData.class);
            if (configData == null) throw new JsonParseException("El archivo está vacío");
            allowedGenerationAreas = sanitize(configData.allowedGenerationAreas);
            mapMaxRequests = clampMapMaxRequests(configData.mapMaxRequests == 2 ? DEFAULT_MAP_MAX_REQUESTS : configData.mapMaxRequests);
            trelloApiKey = configData.trelloApiKey == null ? "" : configData.trelloApiKey.strip();
            tableroBoardId = configData.tableroBoardId == null ? "" : configData.tableroBoardId.strip();
            trelloToken = configData.trelloToken == null ? "" : configData.trelloToken.strip();
            serverIdentitySecret = configData.serverIdentitySecret == null ? "" : configData.serverIdentitySecret.strip();
            // Escribe las claves nuevas en archivos antiguos para que el admin vea dónde van la API key y el token.
            if (serverIdentitySecret.isEmpty()) createServerIdentity();
            else if (configData.trelloApiKey == null || configData.tableroBoardId == null || configData.trelloToken == null) save();
            exportSelections();
            if (migrated && !allowedGenerationAreas.isEmpty()) { save(); Carpet428.LOGGER.info("Configuración de áreas migrada al nuevo formato (minChunk/maxChunk)."); }
        } catch (IOException | JsonParseException exception) {
            allowedGenerationAreas = List.of();
            unreadable = true;
            Carpet428.LOGGER.error("Failed to read config from {}", configPath, exception);
            Carpet428.LOGGER.error("Arregla {} y reinicia el servidor. Mientras tanto no se guardan cambios en él y el servidor no manda su identidad a los clientes.", configPath);
        }
    }

    /** Genera el secreto. Si no se puede guardar no se usa: cambiaría en cada arranque y los jugadores perderían su Mapa. */
    private static void createServerIdentity() {
        serverIdentitySecret = IdentidadServidor.nuevoSecreto();
        if (!save()) serverIdentitySecret = "";
    }

    public static List<AllowedGenerationArea> getAllowedGenerationAreas() {
        return List.copyOf(allowedGenerationAreas);
    }

    public static int getMapMaxRequests() { return mapMaxRequests; }

    public static void setMapMaxRequests(int value) {
        mapMaxRequests = clampMapMaxRequests(value);
        save();
    }

    public static String getTrelloApiKey() { return trelloApiKey; }

    public static String getTableroBoardId() { return tableroBoardId; }

    /** El token de la Cuenta del servidor. Solo para {@link smp.carpet428.tablero.TableroServicio}: nunca se manda ni se escribe en logs. */
    public static String getTrelloToken() { return trelloToken; }

    /** El secreto de la Identidad del servidor. Solo para {@link IdentidadServidor#ids}: nunca se manda ni se escribe en logs. */
    public static String getServerIdentitySecret() { return serverIdentitySecret; }

    /** Si el servidor puede leer el Tablero: API key, token y Tablero puestos. */
    public static boolean tableroListo() { return !trelloApiKey.isEmpty() && !trelloToken.isEmpty() && !tableroBoardId.isEmpty(); }

    public static void setTableroBoardId(String boardId) {
        tableroBoardId = boardId == null ? "" : boardId.strip();
        save();
    }

    public static boolean addAllowedGenerationArea(AllowedGenerationArea area) {
        if (area == null || !area.hasValidSize() || findAreaByName(area.name()).isPresent()) {
            return false;
        }

        List<AllowedGenerationArea> updatedAreas = new ArrayList<>(allowedGenerationAreas);
        updatedAreas.add(normalize(area));
        allowedGenerationAreas = List.copyOf(updatedAreas);
        save();
        return true;
    }

    public static AllowedGenerationArea removeAllowedGenerationAreaByName(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }

        List<AllowedGenerationArea> updatedAreas = new ArrayList<>(allowedGenerationAreas);
        for (int i = 0; i < updatedAreas.size(); i++) {
            AllowedGenerationArea area = updatedAreas.get(i);
            if (area.name().equals(name)) {
                updatedAreas.remove(i);
                allowedGenerationAreas = List.copyOf(updatedAreas);
                save();
                return area;
            }
        }

        return null;
    }

    /** Replaces one area in place, preserving its position (and therefore its map priority). */
    public static boolean replaceAllowedGenerationArea(String existingName, AllowedGenerationArea replacement) {
        if (existingName == null || existingName.isBlank() || replacement == null || !replacement.hasValidSize()) {
            return false;
        }

        List<AllowedGenerationArea> updatedAreas = new ArrayList<>(allowedGenerationAreas);
        for (int i = 0; i < updatedAreas.size(); i++) {
            AllowedGenerationArea current = updatedAreas.get(i);
            if (!current.name().equals(existingName)) {
                continue;
            }
            if (!existingName.equals(replacement.name()) && findAreaByName(replacement.name()).isPresent()) {
                return false;
            }
            updatedAreas.set(i, normalize(replacement));
            allowedGenerationAreas = List.copyOf(updatedAreas);
            save();
            return true;
        }
        return false;
    }

    public static List<AllowedGenerationArea> findAreasContainingChunk(String dimension, int chunkX, int chunkZ) {
        List<AllowedGenerationArea> matchingAreas = new ArrayList<>();
        for (AllowedGenerationArea area : allowedGenerationAreas) {
            if (area.matchesDimension(dimension) && area.containsChunk(chunkX, chunkZ)) {
                matchingAreas.add(area);
            }
        }
        return List.copyOf(matchingAreas);
    }

    public static boolean isChunkInsideAllowedGenerationArea(String dimension, int chunkX, int chunkZ) {
        return !findAreasContainingChunk(dimension, chunkX, chunkZ).isEmpty();
    }

    public static List<AllowedGenerationArea> findAreasByDimension(String dimension) {
        List<AllowedGenerationArea> matchingAreas = new ArrayList<>();
        for (AllowedGenerationArea area : allowedGenerationAreas) {
            if (area.matchesDimension(dimension)) {
                matchingAreas.add(area);
            }
        }
        return List.copyOf(matchingAreas);
    }

    /** Devuelve si se pudo escribir el archivo. */
    public static boolean save() {
        boolean written = writeConfig(new ConfigData(allowedGenerationAreas, mapMaxRequests, trelloApiKey, trelloToken, tableroBoardId, serverIdentitySecret));
        exportSelections();
        return written;
    }

    private static void exportSelections() {
        try {
            ExplorationSelectionExporter.exportAll(configPath.getParent());
        } catch (IOException exception) {
            Carpet428.LOGGER.error("Failed to export exploration selections", exception);
        }
    }

    private static List<AllowedGenerationArea> sanitize(List<AllowedGenerationArea> areas) {
        if (areas == null || areas.isEmpty()) {
            return List.of();
        }

        List<AllowedGenerationArea> sanitizedAreas = new ArrayList<>();
        for (AllowedGenerationArea area : areas) {
            if (area != null && area.hasValidSize()) {
                sanitizedAreas.add(normalize(area));
            }
        }
        return List.copyOf(sanitizedAreas);
    }

    private static int clampMapMaxRequests(int value) { return value < 1 || value > 64 ? DEFAULT_MAP_MAX_REQUESTS : value; }

    private static AllowedGenerationArea normalize(AllowedGenerationArea area) {
        return new AllowedGenerationArea(area.name(), area.normalizedDimension(), area.minChunkX(), area.minChunkZ(), area.maxChunkX(), area.maxChunkZ());
    }

    private static Optional<AllowedGenerationArea> findAreaByName(String name) {
        if (name == null || name.isBlank()) {
            return Optional.empty();
        }

        for (AllowedGenerationArea area : allowedGenerationAreas) {
            if (area.name().equals(name)) {
                return Optional.of(area);
            }
        }

        return Optional.empty();
    }

    private static boolean writeConfig(ConfigData configData) {
        if (unreadable) {
            Carpet428.LOGGER.warn("No se guarda la configuración: {} no se pudo leer al arrancar.", configPath);
            return false;
        }
        try {
            Files.createDirectories(configPath.getParent());
            try (Writer writer = Files.newBufferedWriter(configPath)) {
                GSON.toJson(configData, writer);
            }
            return true;
        } catch (IOException exception) {
            Carpet428.LOGGER.error("Failed to write config to {}", configPath, exception);
            return false;
        }
    }

    private static final class ConfigData {
        @SerializedName("allowedGenerationAreas")
        private final List<AllowedGenerationArea> allowedGenerationAreas;
        @SerializedName("mapMaxRequests")
        private final int mapMaxRequests;
        @SerializedName("trelloApiKey")
        private final String trelloApiKey;
        @SerializedName("trelloToken")
        private final String trelloToken;
        @SerializedName("tableroBoardId")
        private final String tableroBoardId;
        @SerializedName("serverIdentitySecret")
        private final String serverIdentitySecret;

        private ConfigData(List<AllowedGenerationArea> allowedGenerationAreas, int mapMaxRequests, String trelloApiKey, String trelloToken, String tableroBoardId, String serverIdentitySecret) {
            this.allowedGenerationAreas = allowedGenerationAreas == null ? List.of() : List.copyOf(allowedGenerationAreas);
            this.mapMaxRequests = clampMapMaxRequests(mapMaxRequests);
            this.trelloApiKey = trelloApiKey;
            this.trelloToken = trelloToken;
            this.tableroBoardId = tableroBoardId;
            this.serverIdentitySecret = serverIdentitySecret;
        }
    }
}
