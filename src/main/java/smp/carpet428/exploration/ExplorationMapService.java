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
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantReadWriteLock;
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
import smp.carpet428.network.ExplorationMapServerStatsPayload;
import smp.carpet428.network.ExplorationMapTilePayload;
import smp.carpet428.network.ExplorationMapTileUnchangedPayload;

/**
 * Mapa del lado del servidor. Todo se hace en hilos aparte (varios, de baja prioridad) y solo con lo guardado en disco: nunca toca chunks
 * cargados ni el hilo del servidor (lo que el jugador tiene cargado lo pinta su propio cliente).
 * <ul>
 *   <li>Por cada región se guarda un resumen (color, altura y agua de cada columna). Al cambiar el .mca solo se vuelven
 *       a leer los chunks cuya entrada de la cabecera (posición y fecha de guardado) cambió.</li>
 *   <li>Las teselas de cualquier nivel salen de esos resúmenes; su versión depende de la marca de cada .mca.</li>
 *   <li>Mientras alguien tiene el mapa abierto, cada 2 s se miran las fechas de los .mca y se avisa de los que cambiaron.</li>
 * </ul>
 */
public final class ExplorationMapService {
    /** Hilos del mapa: uno menos que los núcleos, entre 2 y 4. Cada tesela se prepara en uno; las regiones llevan su propio candado. */
    private static final int THREADS = Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors() - 1));
    /** Ayudantes para las teselas alejadas: cada uno prepara la miniatura de una región; no mandan trabajo a nadie. */
    private static final ExecutorService REGIONS = Executors.newFixedThreadPool(THREADS, r -> { Thread t = new Thread(r, "428 map region"); t.setDaemon(true); t.setPriority(Thread.MIN_PRIORITY + 1); return t; });
    private static final ThreadPoolExecutor WORKER = new ThreadPoolExecutor(THREADS, THREADS, 0, TimeUnit.MILLISECONDS, new LinkedBlockingQueue<>(), r -> { Thread t = new Thread(r, "428 map"); t.setDaemon(true); t.setPriority(Thread.MIN_PRIORITY + 1); return t; });
    /** Leer y pintar va con el candado de lectura; vaciar la caché, con el de escritura (espera a lo que esté a medias). */
    private static final ReentrantReadWriteLock CLEAR = new ReentrantReadWriteLock();
    /** Candados por región (repartidos en franjas) para no leer ni guardar dos veces el mismo resumen a la vez. */
    private static final Object[] REGION_LOCKS = new Object[256];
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

    private static final Map<RegionKey, Summary> SUMMARIES = lru(8 + THREADS * 4);
    /** Nivel 2 de cada región (128×128, 4 bloques por píxel): de aquí salen los niveles 3 y 4 sin cargar los resúmenes. */
    private static final Map<RegionKey, Thumb> THUMBS = lru(256);
    private static final Map<TileKey, Encoded> TILES = lru(512);
    private static final Map<String, Map<Long, Long>> LAST_SCAN = new ConcurrentHashMap<>();
    private static final AtomicBoolean oldCacheRemoved = new AtomicBoolean();

    // Estadísticas para el HUD de depuración.
    private static final AtomicLong tilesAsked = new AtomicLong(), tilesBuilt = new AtomicLong(), tilesCached = new AtomicLong(), tilesEmpty = new AtomicLong(), tilesFailed = new AtomicLong(),
        tilesSent = new AtomicLong(), tilesUnchanged = new AtomicLong(), bytesSent = new AtomicLong(),
        summariesMemory = new AtomicLong(), summariesDisk = new AtomicLong(), summariesRebuilt = new AtomicLong(), thumbsBuilt = new AtomicLong(),
        chunksRead = new AtomicLong(), chunkErrors = new AtomicLong(), buildNanos = new AtomicLong(), maxBuildNanos = new AtomicLong(), lastBuildNanos = new AtomicLong(),
        chunkNanos = new AtomicLong(), saveNanos = new AtomicLong(), loadNanos = new AtomicLong(), scans = new AtomicLong(), scanNanos = new AtomicLong();
    private static long[] previousRates = new long[3];
    private static long previousRatesAt;

    static {
        for (int i = 0; i < REGION_LOCKS.length; i++) REGION_LOCKS[i] = new Object();
        // La vigilancia de los .mca solo mira fechas: va en su propio hilo, sin ocupar los del mapa.
        WATCH.scheduleWithFixedDelay(() -> { if (!WATCHERS.isEmpty()) try { scan(); } catch (Exception e) { Carpet428.LOGGER.warn("Fallo al vigilar las regiones del mapa", e); } }, WATCH_MS, WATCH_MS, TimeUnit.MILLISECONDS);
        WATCH.scheduleWithFixedDelay(() -> { if (!WATCHERS.isEmpty()) try { sendStats(); } catch (Exception ignored) { } }, 1_000, 1_000, TimeUnit.MILLISECONDS);
    }

    private static Object lock(RegionKey key) { return REGION_LOCKS[(key.hashCode() & 0x7FFFFFFF) % REGION_LOCKS.length]; }

    private ExplorationMapService() { }

    private static <K, V> Map<K, V> lru(int max) {
        return java.util.Collections.synchronizedMap(new LinkedHashMap<>(16, 0.75f, true) { @Override protected boolean removeEldestEntry(Map.Entry<K, V> e) { return size() > max; } });
    }

    /** Al parar el servidor se vacía todo: es estático y la clave no lleva el mundo. */
    public static void onServerStopped() {
        IN_FLIGHT.clear(); WATCHERS.clear();
        WORKER.execute(() -> exclusive(() -> { SUMMARIES.clear(); THUMBS.clear(); TILES.clear(); LAST_SCAN.clear(); oldCacheRemoved.set(false); }));
    }

    // ---------------------------------------------------------------- peticiones

    public static void request(MinecraftServer server, ServerPlayer player, String dimension, int level, int x, int z, long knownVersion) {
        if (!(validDimension(dimension) || MapPainter.roofView(dimension)) || level < 0 || level > MapTiles.MAX_LEVEL || Math.abs(x) > 1_000_000 || Math.abs(z) > 1_000_000) return;
        watch(server, player, dimension);
        tilesAsked.incrementAndGet();
        TileKey key = new TileKey(dimension, level, x, z);
        Map<ServerPlayer, Long> waiting = new ConcurrentHashMap<>(); waiting.put(player, knownVersion);
        Map<ServerPlayer, Long> previous = IN_FLIGHT.putIfAbsent(key, waiting);
        if (previous != null) { previous.put(player, knownVersion); return; }
        Path root = server.getWorldPath(LevelResource.ROOT); Registry<Biome> biomes = biomes(server);
        WORKER.execute(() -> {
            Encoded tile;
            CLEAR.readLock().lock();
            try { tile = tile(root, biomes, key); } catch (Exception e) { tilesFailed.incrementAndGet(); Carpet428.LOGGER.warn("No se pudo preparar la tesela {} {} {},{} del mapa", key.dimension, key.level, key.x, key.z, e); tile = null; }
            finally { CLEAR.readLock().unlock(); }
            Encoded result = tile;
            server.execute(() -> {
                Map<ServerPlayer, Long> players = IN_FLIGHT.remove(key); if (players == null || result == null) return;
                for (var e : players.entrySet()) {
                    ServerPlayer p = e.getKey(); if (p.connection == null) continue;
                    if (e.getValue() == result.version) { if (ServerPlayNetworking.canSend(p, ExplorationMapTileUnchangedPayload.ID)) { tilesUnchanged.incrementAndGet(); ServerPlayNetworking.send(p, new ExplorationMapTileUnchangedPayload(key.dimension, key.level, key.x, key.z, result.version)); } }
                    else if (ServerPlayNetworking.canSend(p, ExplorationMapTilePayload.ID)) { tilesSent.incrementAndGet(); bytesSent.addAndGet(result.data.length); ServerPlayNetworking.send(p, new ExplorationMapTilePayload(key.dimension, key.level, key.x, key.z, result.version, result.data)); }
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
        long now = System.currentTimeMillis(), t0 = System.nanoTime();
        scans.incrementAndGet();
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
        scanNanos.addAndGet(System.nanoTime() - t0);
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
        WORKER.execute(() -> exclusive(() -> {
            for (var r : copy) for (String view : views(dim)) {
                RegionKey key = new RegionKey(view, r.x(), r.z());
                SUMMARIES.remove(key); THUMBS.remove(key);
                try { Files.deleteIfExists(summaryFile(root, key)); } catch (IOException ignored) { }
            }
            TILES.keySet().removeIf(k -> MapPainter.realDimension(k.dimension).equals(dim));
        }));
    }

    /** Borra todos los resúmenes de una dimensión. */
    public static void clearCache(MinecraftServer server, String dimension) {
        String dim = normalizeDimension(dimension); if (dim == null) return;
        Path base = server.getWorldPath(LevelResource.ROOT).resolve("data/carpet428_map");
        WORKER.execute(() -> exclusive(() -> {
            SUMMARIES.keySet().removeIf(k -> MapPainter.realDimension(k.dimension).equals(dim)); THUMBS.keySet().removeIf(k -> MapPainter.realDimension(k.dimension).equals(dim)); TILES.keySet().removeIf(k -> MapPainter.realDimension(k.dimension).equals(dim));
            for (String view : views(dim)) deleteTree(base.resolve(folder(view)));
        }));
    }

    /** Espera a que acaben las teselas a medias y no deja empezar otras mientras tanto. */
    private static void exclusive(Runnable r) {
        CLEAR.writeLock().lock();
        try { r.run(); } finally { CLEAR.writeLock().unlock(); }
    }

    /** Vistas del mapa de una dimensión: ella misma y, en el Nether, la del techo. */
    private static List<String> views(String dim) { return "minecraft:the_nether".equals(dim) ? List.of(dim, dim + MapPainter.ROOF) : List.of(dim); }

    private static String folder(String view) { return view.replace(':', '_').replace('#', '_'); }

    private static void deleteTree(Path dir) {
        if (!Files.isDirectory(dir)) return;
        try (Stream<Path> paths = Files.walk(dir)) { for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p); } catch (IOException ignored) { }
    }

    // ---------------------------------------------------------------- teselas

    private static volatile Encoded empty;

    private static Encoded tile(Path root, Registry<Biome> biomes, TileKey key) {
        Path dir = regionDir(root, MapPainter.realDimension(key.dimension));
        long version = MapTiles.version(key.level, key.x, key.z, r -> stamp(dir.resolve("r." + MapTiles.unpackX(r) + "." + MapTiles.unpackZ(r) + ".mca")));
        if (version == 0) { tilesEmpty.incrementAndGet(); if (empty == null) empty = new Encoded(0, MapTiles.encode(new MapPainter.Columns(MapTiles.SIZE))); return empty; }
        Encoded cached = TILES.get(key);
        if (cached != null && cached.version == version) { tilesCached.incrementAndGet(); return cached; }
        long t0 = System.nanoTime();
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
            // Las regiones de una tesela alejada (hasta 16×16) se preparan en paralelo.
            List<java.util.concurrent.Future<MapPainter.Columns>> parts = new ArrayList<>(n * n);
            for (int j = 0; j < n; j++) for (int i = 0; i < n; i++) {
                RegionKey rk = new RegionKey(key.dimension, rx0 + i, rz0 + j);
                parts.add(n == 1 ? java.util.concurrent.CompletableFuture.completedFuture(thumb(root, biomes, dir, rk)) : REGIONS.submit(() -> thumb(root, biomes, dir, rk)));
            }
            for (int j = 0; j < n; j++) for (int i = 0; i < n; i++) {
                MapPainter.Columns t;
                try { t = parts.get(j * n + i).get(); } catch (Exception e) { t = null; }
                if (t != null) MapTiles.downsample(t, n, out, i * per, j * per);
            }
        }
        Encoded e = new Encoded(version, MapTiles.encode(out));
        TILES.put(key, e);
        long took = System.nanoTime() - t0;
        tilesBuilt.incrementAndGet(); buildNanos.addAndGet(took); lastBuildNanos.set(took); maxBuildNanos.accumulateAndGet(took, Math::max);
        return e;
    }

    private static MapPainter.Columns thumb(Path root, Registry<Biome> biomes, Path dir, RegionKey key) {
        long stamp = stamp(dir.resolve("r." + key.x + "." + key.z + ".mca"));
        if (stamp == 0) return null;
        Thumb t = THUMBS.get(key);
        if (t != null && t.stamp == stamp) return t.cols;
        synchronized (lock(key)) {
            t = THUMBS.get(key);
            if (t != null && t.stamp == stamp) return t.cols;
            Summary s = summary(root, biomes, dir, key);
            if (s == null) return null;
            MapPainter.Columns cols = new MapPainter.Columns(MapTiles.SIZE);
            for (int z = 0; z < MapTiles.SIZE; z++) for (int x = 0; x < MapTiles.SIZE; x++) {
                int src = (z * 4 + 2) * REGION + x * 4 + 2, dst = z * MapTiles.SIZE + x;
                cols.colors[dst] = s.cols.colors[src]; cols.heights[dst] = s.cols.heights[src]; cols.flags[dst] = s.cols.flags[src];
            }
            THUMBS.put(key, new Thumb(s.stamp, cols));
            thumbsBuilt.incrementAndGet();
            return cols;
        }
    }

    // ---------------------------------------------------------------- resúmenes por región

    /** Resumen de una región al día con su .mca; null si la región no existe. Un solo hilo por región a la vez. */
    private static Summary summary(Path root, Registry<Biome> biomes, Path dir, RegionKey key) {
        if (oldCacheRemoved.compareAndSet(false, true)) deleteTree(root.resolve("data/carpet428_map_cache"));
        synchronized (lock(key)) { return summaryLocked(root, biomes, dir, key); }
    }

    private static Summary summaryLocked(Path root, Registry<Biome> biomes, Path dir, RegionKey key) {
        Path mca = dir.resolve("r." + key.x + "." + key.z + ".mca");
        BasicFileAttributes attrs;
        try { attrs = Files.readAttributes(mca, BasicFileAttributes.class); } catch (IOException e) { SUMMARIES.remove(key); return null; }
        long stamp = stamp(attrs);
        if (stamp == 0) return null;
        Summary s = SUMMARIES.get(key);
        if (s != null && s.stamp == stamp) { summariesMemory.incrementAndGet(); return s; }
        Path file = summaryFile(root, key);
        if (s == null) { long t0 = System.nanoTime(); s = load(file); loadNanos.addAndGet(System.nanoTime() - t0); }
        if (s != null && s.stamp == stamp) { summariesDisk.incrementAndGet(); SUMMARIES.put(key, s); return s; }
        if (s == null) s = new Summary();
        long t0 = System.nanoTime();
        update(s, mca, biomes, key, attrs.lastModifiedTime().toMillis(), stamp);
        long t1 = System.nanoTime();
        save(file, s);
        chunkNanos.addAndGet(t1 - t0); saveNanos.addAndGet(System.nanoTime() - t1); summariesRebuilt.incrementAndGet();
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
                chunksRead.incrementAndGet();
                try {
                    CompoundTag nbt = readChunk(file, mca, key.x * REGION_CHUNKS + lx, key.z * REGION_CHUNKS + lz);
                    MapPainter.ChunkView view = nbt == null ? null : MapPainter.nbt(nbt, biomes);
                    if (view != null) MapPainter.paint(view, key.dimension, s.cols, lx * 16, lz * 16);
                    String[] ids = nbt == null ? null : MapPainter.surfaceBiomes(nbt);
                    if (ids != null) s.setBiomes(lx * 16, lz * 16, ids);
                } catch (Exception e) {
                    chunkErrors.incrementAndGet();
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
        return root.resolve("data/carpet428_map").resolve(folder(key.dimension)).resolve("r." + key.x + "." + key.z + ".bin");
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
            CLEAR.readLock().lock();
            try {
                // El cuadrado (64 bloques, alineado) cae siempre dentro de una sola región.
                RegionKey key = new RegionKey(dimension, Math.floorDiv(x0, REGION), Math.floorDiv(z0, REGION));
                Summary s = summary(root, biomes(server), regionDir(root, dimension), key);
                for (int cz = 0; cz < cells; cz++) for (int cx = 0; cx < cells; cx++) {
                    int i = cz * cells + cx; if (out[i] != null) continue;
                    out[i] = s == null ? "" : s.biome(Math.floorMod(x0 + cx * 4 + 2, REGION), Math.floorMod(z0 + cz * 4 + 2, REGION));
                }
            } catch (Exception ignored) { } finally { CLEAR.readLock().unlock(); }
            for (int i = 0; i < out.length; i++) if (out[i] == null) out[i] = "";
            done.accept(out);
        });
    }

    // ---------------------------------------------------------------- estadísticas

    /** Manda cada segundo el estado del mapa del servidor a quien lo tenga abierto o lo esté descargando. */
    private static int statsCount;

    private static void sendStats() {
        long now = System.nanoTime();
        long[] cur = { tilesAsked.get(), tilesBuilt.get(), chunksRead.get() };
        double secs = previousRatesAt == 0 ? 0 : (now - previousRatesAt) / 1e9;
        double[] rate = new double[3];
        for (int i = 0; i < 3; i++) rate[i] = secs <= 0 ? 0 : (cur[i] - previousRates[i]) / secs;
        previousRates = cur; previousRatesAt = now;
        long built = tilesBuilt.get(), rebuilt = summariesRebuilt.get();
        int busy = WORKER.getActiveCount() + ((ThreadPoolExecutor) REGIONS).getActiveCount();
        long fails = tilesFailed.get() + chunkErrors.get();
        // Ticks del servidor: media y peor de los últimos 100 (5 s), y los TPS que salen de ahí.
        MinecraftServer server = WATCHERS.values().iterator().next().server;
        long[] ticks = server.getTickTimesNanos();
        long sum = 0, worst = 0; int count = 0;
        for (long t : ticks) if (t > 0) { sum += t; worst = Math.max(worst, t); count++; }
        double mspt = count == 0 ? 0 : sum / 1e6 / count, worstMs = worst / 1e6;
        float rateTarget = server.tickRateManager().tickrate();
        double tps = mspt <= 0 ? rateTarget : Math.min(rateTarget, 1000 / mspt);
        double budget = 1000.0 / rateTarget;
        String color = mspt < budget / 2 ? "§a" : mspt < budget ? "§e" : "§c";
        String tickLine = String.format("TPS %.1f · MSPT %s%.1f ms§r (peor %.0f ms)", tps, color, mspt, worstMs);
        if (++statsCount % 5 == 0) Carpet428.LOGGER.info("[mapa] TPS {} · MSPT {} ms (peor {} ms) · hilos ocupados {}/{} · en cola {} · esperando {} · hechas {}/s · regiones del .mca {} · chunks {}/s",
            String.format("%.1f", tps), String.format("%.1f", mspt), String.format("%.0f", worstMs), busy, THREADS * 2, WORKER.getQueue().size(), IN_FLIGHT.size(), String.format("%.1f", rate[1]), rebuilt, String.format("%.0f", rate[2]));
        List<String> lines = List.of(
            String.format("§bServidor§r · %s · hilos %d/%d · cola %d · esperando %d · %.0f/s", tickLine, busy, THREADS * 2, WORKER.getQueue().size(), IN_FLIGHT.size(), rate[1]),
            String.format("Teselas: hechas %d · media %s · máx %s · enviadas %.1f MB · iguales %d", built, ms(built == 0 ? 0 : buildNanos.get() / built), ms(maxBuildNanos.get()), bytesSent.get() / 1048576.0, tilesUnchanged.get()),
            String.format("Regiones: del .mca %d (%s c/u) · del disco %d · en memoria %d · chunks %d (%.0f/s)%s", rebuilt, ms(rebuilt == 0 ? 0 : (chunkNanos.get() + saveNanos.get()) / rebuilt), summariesDisk.get(), summariesMemory.get(), chunksRead.get(), rate[2], fails == 0 ? "" : " · §cerrores " + fails + "§r"));
        for (Watch w : WATCHERS.values()) {
            ServerPlayer p = w.player;
            w.server.execute(() -> { if (p.connection != null && ServerPlayNetworking.canSend(p, ExplorationMapServerStatsPayload.ID)) ServerPlayNetworking.send(p, new ExplorationMapServerStatsPayload(lines)); });
        }
    }

    private static String ms(long nanos) { return nanos >= 1_000_000_000L ? String.format("%.1f s", nanos / 1e9) : String.format("%d ms", nanos / 1_000_000); }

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
