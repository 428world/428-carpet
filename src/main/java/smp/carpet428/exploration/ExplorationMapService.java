package smp.carpet428.exploration;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.GZIPInputStream;
import java.util.zip.InflaterInputStream;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.storage.LevelResource;
import smp.carpet428.Carpet428;
import smp.carpet428.network.ExplorationMapClearCachePayload;
import smp.carpet428.network.ExplorationMapRegionsPayload;
import smp.carpet428.network.ExplorationMapTilePayload;
import smp.carpet428.network.ExplorationMapTileUnchangedPayload;

/**
 * Mapa del lado del servidor. Todo se hace en un hilo aparte y solo con lo guardado en disco: nunca toca chunks
 * cargados ni el hilo del servidor (lo que el jugador tiene cargado lo pinta su propio cliente).
 * <ul>
 *   <li>Por cada región se guarda un resumen (color, altura y agua de cada columna). Al cambiar el .mca solo se vuelven
 *       a leer los chunks cuya entrada de la cabecera (posición y fecha de guardado) cambió.</li>
 *   <li>Las teselas de cualquier nivel salen de esos resúmenes; su versión depende de la marca de cada .mca.</li>
 *   <li>Mientras alguien tiene el mapa abierto, cada 2 s se miran las fechas de los .mca y se avisa de los que cambiaron.</li>
 * </ul>
 */
public final class ExplorationMapService {
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "428 map"); t.setDaemon(true); t.setPriority(Thread.MIN_PRIORITY + 1); return t; });
    private static final ScheduledExecutorService WATCH = Executors.newSingleThreadScheduledExecutor(r -> { Thread t = new Thread(r, "428 map watch"); t.setDaemon(true); return t; });
    /** Cada cuánto se miran las fechas de los .mca mientras alguien tiene el mapa abierto. */
    private static final long WATCH_MS = 2_000;
    /** Sin noticias del cliente en este tiempo, se da el mapa por cerrado. */
    private static final long WATCH_TIMEOUT_MS = 20_000;
    private static final int REGION = 512, REGION_CHUNKS = 32;
    private static final int MAGIC = 0x428E0000 | MapPainter.FORMAT;

    /** Jugadores esperando cada tesela que se está preparando, con la versión que ya tienen. */
    private static final Map<TileKey, Map<ServerPlayer, Long>> IN_FLIGHT = new ConcurrentHashMap<>();
    /** Jugadores con el mapa abierto y la dimensión que miran. */
    private static final Map<UUID, Watch> WATCHERS = new ConcurrentHashMap<>();

    // Solo se tocan en el hilo del mapa.
    private static final Map<RegionKey, Summary> SUMMARIES = lru(12);
    /** Nivel 2 de cada región (128×128, 4 bloques por píxel): de aquí salen los niveles 3 y 4 sin cargar los resúmenes. */
    private static final Map<RegionKey, Thumb> THUMBS = lru(256);
    private static final Map<TileKey, Encoded> TILES = lru(512);
    private static final Map<String, Map<Long, Long>> LAST_SCAN = new HashMap<>();
    private static boolean oldCacheRemoved;

    static {
        WATCH.scheduleWithFixedDelay(() -> { if (!WATCHERS.isEmpty()) WORKER.execute(ExplorationMapService::scan); }, WATCH_MS, WATCH_MS, TimeUnit.MILLISECONDS);
    }

    private ExplorationMapService() { }

    private static <K, V> Map<K, V> lru(int max) {
        return new LinkedHashMap<>(16, 0.75f, true) { @Override protected boolean removeEldestEntry(Map.Entry<K, V> e) { return size() > max; } };
    }

    /** Al parar el servidor se vacía todo: es estático y la clave no lleva el mundo. */
    public static void onServerStopped() {
        IN_FLIGHT.clear(); WATCHERS.clear();
        WORKER.execute(() -> { SUMMARIES.clear(); THUMBS.clear(); TILES.clear(); LAST_SCAN.clear(); oldCacheRemoved = false; });
    }

    // ---------------------------------------------------------------- peticiones

    public static void request(MinecraftServer server, ServerPlayer player, String dimension, int level, int x, int z, long knownVersion) {
        if (!validDimension(dimension) || level < 0 || level > MapTiles.MAX_LEVEL || Math.abs(x) > 1_000_000 || Math.abs(z) > 1_000_000) return;
        watch(server, player, dimension);
        TileKey key = new TileKey(dimension, level, x, z);
        Map<ServerPlayer, Long> waiting = new ConcurrentHashMap<>(); waiting.put(player, knownVersion);
        Map<ServerPlayer, Long> previous = IN_FLIGHT.putIfAbsent(key, waiting);
        if (previous != null) { previous.put(player, knownVersion); return; }
        Path root = server.getWorldPath(LevelResource.ROOT); Registry<Biome> biomes = biomes(server);
        WORKER.execute(() -> {
            Encoded tile;
            try { tile = tile(root, biomes, key); } catch (Exception e) { Carpet428.LOGGER.warn("No se pudo preparar la tesela {} {} {},{} del mapa", key.dimension, key.level, key.x, key.z, e); tile = null; }
            Encoded result = tile;
            server.execute(() -> {
                Map<ServerPlayer, Long> players = IN_FLIGHT.remove(key); if (players == null || result == null) return;
                for (var e : players.entrySet()) {
                    ServerPlayer p = e.getKey(); if (p.connection == null) continue;
                    if (e.getValue() == result.version) { if (ServerPlayNetworking.canSend(p, ExplorationMapTileUnchangedPayload.ID)) ServerPlayNetworking.send(p, new ExplorationMapTileUnchangedPayload(key.dimension, key.level, key.x, key.z, result.version)); }
                    else if (ServerPlayNetworking.canSend(p, ExplorationMapTilePayload.ID)) ServerPlayNetworking.send(p, new ExplorationMapTilePayload(key.dimension, key.level, key.x, key.z, result.version, result.data));
                }
            });
        });
    }

    /** Lista completa de regiones con su marca. Desde aquí el jugador queda avisado de los cambios mientras siga con el mapa abierto. */
    public static void regions(MinecraftServer server, ServerPlayer player, String dimension) {
        if (!validDimension(dimension)) return;
        watch(server, player, dimension);
        Path dir = regionDir(server.getWorldPath(LevelResource.ROOT), dimension);
        WORKER.execute(() -> {
            Map<Long, Long> now = list(dir);
            LAST_SCAN.putIfAbsent(dimension, now);
            send(server, player, dimension, true, now);
        });
    }

    /** El cliente sigue con el mapa abierto (lo dice cada segundo al pedir el estado). */
    public static void keepWatching(ServerPlayer player) {
        Watch w = WATCHERS.get(player.getUUID());
        if (w != null) WATCHERS.put(player.getUUID(), new Watch(w.server, player, w.dimension, System.currentTimeMillis()));
    }

    private static void watch(MinecraftServer server, ServerPlayer player, String dimension) {
        WATCHERS.put(player.getUUID(), new Watch(server, player, dimension, System.currentTimeMillis()));
    }

    /** Mira las fechas de los .mca de las dimensiones que alguien mira y avisa de las regiones que cambiaron. */
    private static void scan() {
        long now = System.currentTimeMillis();
        WATCHERS.values().removeIf(w -> now - w.seen > WATCH_TIMEOUT_MS || w.player.hasDisconnected());
        Map<String, List<Watch>> byDimension = new HashMap<>();
        for (Watch w : WATCHERS.values()) byDimension.computeIfAbsent(w.dimension, d -> new ArrayList<>()).add(w);
        for (var e : byDimension.entrySet()) {
            MinecraftServer server = e.getValue().get(0).server;
            Map<Long, Long> current = list(regionDir(server.getWorldPath(LevelResource.ROOT), e.getKey()));
            Map<Long, Long> previous = LAST_SCAN.put(e.getKey(), current);
            if (previous == null) continue;
            Map<Long, Long> changed = new HashMap<>();
            for (var r : current.entrySet()) if (!r.getValue().equals(previous.get(r.getKey()))) changed.put(r.getKey(), r.getValue());
            for (Long r : previous.keySet()) if (!current.containsKey(r)) changed.put(r, 0L);
            if (changed.isEmpty()) continue;
            for (Watch w : e.getValue()) send(w.server, w.player, e.getKey(), false, changed);
        }
    }

    private static void send(MinecraftServer server, ServerPlayer player, String dimension, boolean full, Map<Long, Long> regions) {
        int n = Math.min(regions.size(), ExplorationMapRegionsPayload.MAX); long[] keys = new long[n], stamps = new long[n]; int i = 0;
        for (var e : regions.entrySet()) { if (i >= n) break; keys[i] = e.getKey(); stamps[i++] = e.getValue(); }
        server.execute(() -> { if (player.connection != null && ServerPlayNetworking.canSend(player, ExplorationMapRegionsPayload.ID)) ServerPlayNetworking.send(player, new ExplorationMapRegionsPayload(dimension, full, keys, stamps)); });
    }

    /** Regiones de la carpeta con su marca. Una sola lectura de atributos por archivo. */
    private static Map<Long, Long> list(Path dir) {
        Map<Long, Long> out = new HashMap<>();
        if (!Files.isDirectory(dir)) return out;
        try (Stream<Path> files = Files.list(dir)) {
            files.forEach(f -> {
                String[] p = f.getFileName().toString().split("\\.");
                if (p.length != 4 || !p[0].equals("r") || !p[3].equals("mca")) return;
                try { long s = stamp(Files.readAttributes(f, BasicFileAttributes.class)); if (s != 0) out.put(MapTiles.pack(Integer.parseInt(p[1]), Integer.parseInt(p[2])), s); } catch (NumberFormatException | IOException ignored) { }
            });
        } catch (IOException ignored) { }
        return out;
    }

    private static long stamp(BasicFileAttributes a) { long s = a.lastModifiedTime().toMillis() ^ a.size() * 0x9E3779B97F4A7C15L; return a.size() < 8192 ? 0 : (s == 0 ? 1 : s); }
    private static long stamp(Path mca) { try { return stamp(Files.readAttributes(mca, BasicFileAttributes.class)); } catch (IOException e) { return 0; } }

    // ---------------------------------------------------------------- limpiar

    /** Borra el resumen de unas regiones para que se vuelvan a leer enteras. */
    public static void clearRegions(MinecraftServer server, String dimension, List<ExplorationMapClearCachePayload.TileCoord> regions) {
        String dim = normalizeDimension(dimension); if (dim == null) return;
        Path root = server.getWorldPath(LevelResource.ROOT);
        List<ExplorationMapClearCachePayload.TileCoord> copy = List.copyOf(regions);
        WORKER.execute(() -> {
            for (var r : copy) {
                RegionKey key = new RegionKey(dim, r.x(), r.z());
                SUMMARIES.remove(key); THUMBS.remove(key);
                try { Files.deleteIfExists(summaryFile(root, key)); } catch (IOException ignored) { }
            }
            TILES.keySet().removeIf(k -> k.dimension.equals(dim));
        });
    }

    /** Borra todos los resúmenes de una dimensión. */
    public static void clearCache(MinecraftServer server, String dimension) {
        String dim = normalizeDimension(dimension); if (dim == null) return;
        Path dir = server.getWorldPath(LevelResource.ROOT).resolve("data/carpet428_map").resolve(dim.replace(':', '_'));
        WORKER.execute(() -> {
            SUMMARIES.keySet().removeIf(k -> k.dimension.equals(dim)); THUMBS.keySet().removeIf(k -> k.dimension.equals(dim)); TILES.keySet().removeIf(k -> k.dimension.equals(dim));
            deleteTree(dir);
        });
    }

    private static void deleteTree(Path dir) {
        if (!Files.isDirectory(dir)) return;
        try (Stream<Path> paths = Files.walk(dir)) { for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p); } catch (IOException ignored) { }
    }

    // ---------------------------------------------------------------- teselas

    private static Encoded empty;

    private static Encoded tile(Path root, Registry<Biome> biomes, TileKey key) {
        Path dir = regionDir(root, key.dimension);
        long version = MapTiles.version(key.level, key.x, key.z, r -> stamp(dir.resolve("r." + MapTiles.unpackX(r) + "." + MapTiles.unpackZ(r) + ".mca")));
        if (version == 0) { if (empty == null) empty = new Encoded(0, MapTiles.encode(new MapPainter.Columns(MapTiles.SIZE))); return empty; }
        Encoded cached = TILES.get(key);
        if (cached != null && cached.version == version) return cached;
        MapPainter.Columns out = new MapPainter.Columns(MapTiles.SIZE);
        int rx0 = MapTiles.minRegion(key.level, key.x), rz0 = MapTiles.minRegion(key.level, key.z);
        if (key.level < 2) {
            Summary s = summary(root, biomes, dir, new RegionKey(key.dimension, rx0, rz0));
            if (s != null) {
                int step = 1 << key.level, off = step / 2, b = MapTiles.blocks(key.level);
                int ox = key.x * b - rx0 * REGION, oz = key.z * b - rz0 * REGION;
                for (int z = 0; z < MapTiles.SIZE; z++) for (int x = 0; x < MapTiles.SIZE; x++) {
                    int src = (oz + z * step + off) * REGION + ox + x * step + off, dst = z * MapTiles.SIZE + x;
                    out.colors[dst] = s.cols.colors[src]; out.heights[dst] = s.cols.heights[src]; out.flags[dst] = s.cols.flags[src];
                }
            }
        } else {
            int n = 1 << (key.level - 2), per = MapTiles.SIZE / n;
            for (int j = 0; j < n; j++) for (int i = 0; i < n; i++) {
                MapPainter.Columns t = thumb(root, biomes, dir, new RegionKey(key.dimension, rx0 + i, rz0 + j));
                if (t != null) MapTiles.downsample(t, n, out, i * per, j * per);
            }
        }
        Encoded e = new Encoded(version, MapTiles.encode(out));
        TILES.put(key, e);
        return e;
    }

    private static MapPainter.Columns thumb(Path root, Registry<Biome> biomes, Path dir, RegionKey key) {
        long stamp = stamp(dir.resolve("r." + key.x + "." + key.z + ".mca"));
        if (stamp == 0) return null;
        Thumb t = THUMBS.get(key);
        if (t != null && t.stamp == stamp) return t.cols;
        Summary s = summary(root, biomes, dir, key);
        if (s == null) return null;
        MapPainter.Columns cols = new MapPainter.Columns(MapTiles.SIZE);
        for (int z = 0; z < MapTiles.SIZE; z++) for (int x = 0; x < MapTiles.SIZE; x++) {
            int src = (z * 4 + 2) * REGION + x * 4 + 2, dst = z * MapTiles.SIZE + x;
            cols.colors[dst] = s.cols.colors[src]; cols.heights[dst] = s.cols.heights[src]; cols.flags[dst] = s.cols.flags[src];
        }
        THUMBS.put(key, new Thumb(s.stamp, cols));
        return cols;
    }

    // ---------------------------------------------------------------- resúmenes por región

    /** Resumen de una región al día con su .mca; null si la región no existe. */
    private static Summary summary(Path root, Registry<Biome> biomes, Path dir, RegionKey key) {
        if (!oldCacheRemoved) { oldCacheRemoved = true; deleteTree(root.resolve("data/carpet428_map_cache")); }
        Path mca = dir.resolve("r." + key.x + "." + key.z + ".mca");
        BasicFileAttributes attrs;
        try { attrs = Files.readAttributes(mca, BasicFileAttributes.class); } catch (IOException e) { SUMMARIES.remove(key); return null; }
        long stamp = stamp(attrs);
        if (stamp == 0) return null;
        Summary s = SUMMARIES.get(key);
        if (s != null && s.stamp == stamp) return s;
        Path file = summaryFile(root, key);
        if (s == null) s = load(file);
        if (s != null && s.stamp == stamp) { SUMMARIES.put(key, s); return s; }
        if (s == null) s = new Summary();
        update(s, mca, biomes, key, attrs.lastModifiedTime().toMillis(), stamp);
        save(file, s);
        SUMMARIES.put(key, s);
        return s;
    }

    /**
     * Vuelve a pintar solo los chunks cuya entrada en la cabecera del .mca cambió (posición o fecha de guardado).
     * La fecha va en segundos, así que los guardados en el mismo segundo que la lectura anterior también se repasan.
     */
    private static void update(Summary s, Path mca, Registry<Biome> biomes, RegionKey key, long mtime, long stamp) {
        try (RandomAccessFile file = new RandomAccessFile(mca.toFile(), "r")) {
            byte[] header = new byte[8192]; file.readFully(header);
            int[] loc = new int[1024], ts = new int[1024];
            for (int i = 0; i < 1024; i++) { loc[i] = readInt(header, i * 4); ts[i] = readInt(header, 4096 + i * 4); }
            long previousSecond = s.mtime / 1000;
            for (int i = 0; i < 1024; i++) {
                boolean changed = loc[i] != s.loc[i] || ts[i] != s.ts[i] || (s.mtime != 0 && ts[i] != 0 && ts[i] >= previousSecond - 1);
                if (!changed) continue;
                int lx = i % REGION_CHUNKS, lz = i / REGION_CHUNKS;
                s.cols.clear(lx * 16, lz * 16, 16);
                s.clearBiomes(lx * 16, lz * 16);
                if (loc[i] == 0) continue;
                try {
                    CompoundTag nbt = readChunk(file, mca, key.x * REGION_CHUNKS + lx, key.z * REGION_CHUNKS + lz);
                    MapPainter.ChunkView view = nbt == null ? null : MapPainter.nbt(nbt, biomes);
                    if (view != null) MapPainter.paint(view, key.dimension, s.cols, lx * 16, lz * 16);
                    String[] ids = nbt == null ? null : MapPainter.surfaceBiomes(nbt);
                    if (ids != null) s.setBiomes(lx * 16, lz * 16, ids);
                } catch (Exception e) {
                    ts[i] = 0; // Se reintenta la próxima vez (p. ej. el servidor lo estaba escribiendo).
                }
            }
            s.loc = loc; s.ts = ts; s.mtime = mtime; s.stamp = stamp;
        } catch (IOException e) {
            s.stamp = 0; // Ilegible ahora mismo: no se da por buena.
        }
    }

    private static int readInt(byte[] b, int o) { return (b[o] & 255) << 24 | (b[o + 1] & 255) << 16 | (b[o + 2] & 255) << 8 | (b[o + 3] & 255); }

    private static Path summaryFile(Path root, RegionKey key) {
        return root.resolve("data/carpet428_map").resolve(key.dimension.replace(':', '_')).resolve("r." + key.x + "." + key.z + ".bin");
    }

    private static Summary load(Path file) {
        if (!Files.isRegularFile(file)) return null;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new InflaterInputStream(Files.newInputStream(file)), 65536))) {
            if (in.readInt() != MAGIC) return null;
            Summary s = new Summary(); s.stamp = in.readLong(); s.mtime = in.readLong();
            for (int i = 0; i < 1024; i++) s.loc[i] = in.readInt();
            for (int i = 0; i < 1024; i++) s.ts[i] = in.readInt();
            for (int i = 0; i < s.cols.colors.length; i++) s.cols.colors[i] = in.readInt();
            for (int i = 0; i < s.cols.heights.length; i++) s.cols.heights[i] = in.readShort();
            in.readFully(s.cols.flags);
            int names = in.readUnsignedByte();
            for (int i = 0; i < names; i++) s.biomeNames.add(in.readUTF());
            in.readFully(s.biomes);
            return s;
        } catch (IOException e) {
            return null;
        }
    }

    private static void save(Path file, Summary s) {
        if (s.stamp == 0) return;
        try {
            Files.createDirectories(file.getParent());
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new DeflaterOutputStream(Files.newOutputStream(tmp)), 65536))) {
                out.writeInt(MAGIC); out.writeLong(s.stamp); out.writeLong(s.mtime);
                for (int v : s.loc) out.writeInt(v);
                for (int v : s.ts) out.writeInt(v);
                for (int v : s.cols.colors) out.writeInt(v);
                for (short v : s.cols.heights) out.writeShort(v);
                out.write(s.cols.flags);
                out.writeByte(s.biomeNames.size());
                for (String name : s.biomeNames) out.writeUTF(name);
                out.write(s.biomes);
            }
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ignored) { }
    }

    private static CompoundTag readChunk(RandomAccessFile file, Path region, int chunkX, int chunkZ) throws IOException {
        int localX = Math.floorMod(chunkX, 32), localZ = Math.floorMod(chunkZ, 32); file.seek((localX + localZ * 32L) * 4); int location = file.readInt(); int sector = location >>> 8; if (sector < 2) return null;
        file.seek(sector * 4096L); int length = file.readInt(); if (length < 2 || length > 1_048_576) return null; int version = file.readUnsignedByte(); byte[] data = new byte[length - 1]; file.readFully(data); int compression = version & 0x7F; InputStream raw;
        if ((version & 0x80) != 0) { Path external = region.resolveSibling("c." + chunkX + "." + chunkZ + ".mcc"); if (!Files.isRegularFile(external)) return null; raw = Files.newInputStream(external); } else raw = new ByteArrayInputStream(data);
        try (raw; InputStream decoded = switch (compression) { case 1 -> new GZIPInputStream(raw); case 2 -> new InflaterInputStream(raw); case 3 -> raw; default -> null; }) { return decoded == null ? null : NbtIo.read(new DataInputStream(decoded)); }
    }

    // ---------------------------------------------------------------- utilidades

    private static Registry<Biome> biomes(MinecraftServer server) { try { return server.registryAccess().lookupOrThrow(Registries.BIOME); } catch (Exception e) { return null; } }
    private static boolean validDimension(String d) { return "minecraft:overworld".equals(d) || "minecraft:the_nether".equals(d) || "minecraft:the_end".equals(d); }
    private static String normalizeDimension(String dimension) { return switch (dimension) { case "overworld", "minecraft:overworld" -> "minecraft:overworld"; case "nether", "minecraft:the_nether" -> "minecraft:the_nether"; case "end", "minecraft:the_end" -> "minecraft:the_end"; default -> null; }; }

    /** Carpeta de regiones: 26.x usa dimensions/<ns>/<nombre>/region; los mundos antiguos, region, DIM-1 y DIM1. */
    /**
     * Rellena las celdas null de {@code out} (cuadrado de {@code cells}² celdas de 4 bloques desde x0, z0) con el
     * bioma de superficie según el resumen de la región (el mismo que se guarda en disco para el mapa); "" donde no hay
     * chunk guardado. Se resuelve en el hilo del mapa; si el resumen ya está al día no lee el .mca.
     */
    public static void savedBiomes(MinecraftServer server, String dimension, int x0, int z0, int cells, String[] out, java.util.function.Consumer<String[]> done) {
        Path root = server.getWorldPath(LevelResource.ROOT);
        WORKER.execute(() -> {
            try {
                // El cuadrado (64 bloques, alineado) cae siempre dentro de una sola región.
                RegionKey key = new RegionKey(dimension, Math.floorDiv(x0, REGION), Math.floorDiv(z0, REGION));
                Summary s = summary(root, biomes(server), regionDir(root, dimension), key);
                for (int cz = 0; cz < cells; cz++) for (int cx = 0; cx < cells; cx++) {
                    int i = cz * cells + cx; if (out[i] != null) continue;
                    out[i] = s == null ? "" : s.biome(Math.floorMod(x0 + cx * 4 + 2, REGION), Math.floorMod(z0 + cz * 4 + 2, REGION));
                }
            } catch (Exception ignored) { }
            for (int i = 0; i < out.length; i++) if (out[i] == null) out[i] = "";
            done.accept(out);
        });
    }

    static Path regionDir(Path root, String dimension) {
        int colon = dimension.indexOf(':');
        Path modern = root.resolve("dimensions").resolve(dimension.substring(0, colon)).resolve(dimension.substring(colon + 1)).resolve("region");
        if (Files.isDirectory(modern)) return modern;
        return switch (dimension) { case "minecraft:the_nether" -> root.resolve("DIM-1/region"); case "minecraft:the_end" -> root.resolve("DIM1/region"); default -> root.resolve("region"); };
    }

    /** Nombre del bloque de una entrada de paleta (lo usa el test). */
    static String paletteName(ListTag palette, int index) { return MapPainter.paletteName(palette, index); }

    /** Resumen de una región de 512×512 columnas, con la cabecera del .mca con la que se pintó. */
    private static final class Summary {
        final MapPainter.Columns cols = new MapPainter.Columns(REGION);
        int[] loc = new int[1024], ts = new int[1024];
        long mtime, stamp;
        /** Bioma de superficie de cada columna: 0 = sin datos, n = biomeNames[n - 1]. */
        final byte[] biomes = new byte[REGION * REGION];
        final List<String> biomeNames = new ArrayList<>();

        String biome(int x, int z) { int n = biomes[z * REGION + x] & 255; return n == 0 || n > biomeNames.size() ? "" : biomeNames.get(n - 1); }

        void clearBiomes(int x0, int z0) { for (int z = 0; z < 16; z++) java.util.Arrays.fill(biomes, (z0 + z) * REGION + x0, (z0 + z) * REGION + x0 + 16, (byte) 0); }

        void setBiomes(int x0, int z0, String[] ids) {
            for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                String id = ids[x + z * 16]; if (id == null) continue;
                int n = biomeNames.indexOf(id);
                if (n < 0) { if (biomeNames.size() >= 255) continue; biomeNames.add(id); n = biomeNames.size() - 1; }
                biomes[(z0 + z) * REGION + x0 + x] = (byte) (n + 1);
            }
        }
    }

    private record Thumb(long stamp, MapPainter.Columns cols) { }
    private record Encoded(long version, byte[] data) { }
    private record RegionKey(String dimension, int x, int z) { }
    private record TileKey(String dimension, int level, int x, int z) { }
    private record Watch(MinecraftServer server, ServerPlayer player, String dimension, long seen) { }

}
