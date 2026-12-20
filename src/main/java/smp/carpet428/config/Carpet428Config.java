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
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFileAttributes;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public final class Carpet428Config {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting()
        .registerTypeAdapter(AllowedGenerationArea.class, (JsonDeserializer<AllowedGenerationArea>)(json, type, context) -> {
            try { return readArea(json.getAsJsonObject()); }
            catch (RuntimeException e) { throw new JsonParseException("Área mal escrita: " + json, e); } // Falta un campo o no es del tipo que toca.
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

    private static AllowedGenerationArea readArea(JsonObject obj) {
        String name = obj.get("name").getAsString();
        String dim = obj.has("dimension") ? obj.get("dimension").getAsString() : "minecraft:overworld";
        if (obj.has("minChunkX")) {
            return new AllowedGenerationArea(name, dim,
                obj.get("minChunkX").getAsInt(), obj.get("minChunkZ").getAsInt(),
                obj.get("maxChunkX").getAsInt(), obj.get("maxChunkZ").getAsInt());
        }
        int cx = obj.get("centerX").getAsInt(), cz = obj.get("centerZ").getAsInt(), s = obj.has("size") ? obj.get("size").getAsInt() : 0;
        return AllowedGenerationArea.fromCenter(name, dim, cx, cz, s);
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
            if (serverIdentitySecret.isEmpty()) createServerIdentity();
            // Escribe las claves nuevas en archivos antiguos para que el admin vea dónde van la API key y el token.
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
        return saveAreas(updatedAreas);
    }

    /** Cambia las áreas y las guarda. Si no se pueden guardar se quedan como estaban y devuelve {@code false}. */
    private static boolean saveAreas(List<AllowedGenerationArea> areas) {
        List<AllowedGenerationArea> previous = allowedGenerationAreas;
        allowedGenerationAreas = List.copyOf(areas);
        if (save()) return true;
        allowedGenerationAreas = previous;
        return false;
    }

    /** Devuelve el área quitada, o {@code null} si no estaba o no se pudo guardar el cambio. */
    public static AllowedGenerationArea removeAllowedGenerationAreaByName(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }

        List<AllowedGenerationArea> updatedAreas = new ArrayList<>(allowedGenerationAreas);
        for (int i = 0; i < updatedAreas.size(); i++) {
            AllowedGenerationArea area = updatedAreas.get(i);
            if (area.name().equals(name)) {
                updatedAreas.remove(i);
                return saveAreas(updatedAreas) ? area : null;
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
            return saveAreas(updatedAreas);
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

    /** Devuelve si se pudo escribir el archivo. Si no, tampoco se tocan las selecciones, que salen de él. */
    public static boolean save() {
        boolean written = writeConfig(new ConfigData(allowedGenerationAreas, mapMaxRequests, trelloApiKey, trelloToken, tableroBoardId, serverIdentitySecret));
        if (written) exportSelections();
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
            replaceFile(configPath, GSON.toJson(configData));
            return true;
        } catch (IOException exception) {
            Carpet428.LOGGER.error("Failed to write config to {}", configPath, exception);
            return false;
        }
    }

    /** Escribe el texto en un archivo aparte y lo pone en lugar del otro de una vez: un corte o un disco lleno no lo dejan a medias. */
    private static void replaceFile(Path file, String text) throws IOException {
        // Si es un enlace se cambia su destino, que puede no existir todavía.
        if (Files.isSymbolicLink(file)) file = Files.exists(file) ? file.toRealPath() : file.resolveSibling(Files.readSymbolicLink(file));
        Files.createDirectories(file.getParent());
        Path temp = Files.createTempFile(file.getParent(), file.getFileName().toString(), ".tmp"); // Solo lo puede leer quien lo crea.
        try {
            try (FileChannel channel = FileChannel.open(temp, StandardOpenOption.WRITE)) {
                ByteBuffer bytes = StandardCharsets.UTF_8.encode(text);
                while (bytes.hasRemaining()) channel.write(bytes);
                channel.force(true);
            }
            if (Files.exists(file)) copyPermissions(file, temp);
            try { Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
            catch (AtomicMoveNotSupportedException e) { Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING); }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private static void copyPermissions(Path from, Path to) throws IOException {
        PosixFileAttributeView source = Files.getFileAttributeView(from, PosixFileAttributeView.class), target = Files.getFileAttributeView(to, PosixFileAttributeView.class);
        if (source == null || target == null) return; // Windows: hereda los de la carpeta.
        PosixFileAttributes original = source.readAttributes();
        Set<PosixFilePermission> permissions = EnumSet.noneOf(PosixFilePermission.class);
        permissions.addAll(original.permissions());
        try { if (!original.owner().equals(target.readAttributes().owner())) target.setOwner(original.owner()); }
        catch (IOException ignored) { } // Solo puede root.
        try { if (!original.group().equals(target.readAttributes().group())) target.setGroup(original.group()); }
        catch (IOException e) {
            // Los permisos de grupo eran para otro grupo: al de ahora no se le dan.
            permissions.removeAll(EnumSet.of(PosixFilePermission.GROUP_READ, PosixFilePermission.GROUP_WRITE, PosixFilePermission.GROUP_EXECUTE));
        }
        target.setPermissions(permissions);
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
