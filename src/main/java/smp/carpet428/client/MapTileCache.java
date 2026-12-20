package smp.carpet428.client;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import smp.carpet428.Carpet428;
import smp.carpet428.exploration.IdentidadServidor.Conexion;
import smp.carpet428.exploration.IdentidadServidor.Mapa;
import smp.carpet428.exploration.MapPainter;

/**
 * Teselas del mapa ya recibidas: en memoria y en disco ({@code .minecraft/carpet428/map-cache}), separadas por Mapa. Cada
 * operación recibe el suyo y lo conserva hasta terminar, aunque mientras tanto se cambie de servidor. Al abrir el mapa
 * salen al momento; al servidor solo se le piden las que tienen otra versión.
 */
final class MapTileCache {
    private static final int MAX_TILES = 1024;
    /** Cabecera de cada fichero: este prefijo y, en los 16 bits de abajo, el formato. */
    private static final int MAGIC_PREFIX = 0x428C0000, MAGIC = MAGIC_PREFIX | MapPainter.FORMAT;
    /**
     * Formato más antiguo que se sigue leyendo: el de 1.0.0 a 1.1.1, que guarda los píxeles igual. Súbelo
     * si cambia cómo se guardan en {@link smp.carpet428.exploration.MapTiles}: los de antes ya no se podrían leer. Al subir
     * {@link MapPainter#FORMAT} no se pierde lo guardado: se enseña y el servidor manda lo que haya pintado de otra forma.
     */
    private static final int OLDEST_FORMAT = 8;
    /** Escrituras y borrados, en orden. */
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "428 map cache"); t.setDaemon(true); return t; });
    /** Lecturas (y su descompresión), en paralelo y sin esperar a que terminen las escrituras (solo a una herencia): lo que se ve sale antes. */
    private static final ExecutorService READ = Executors.newFixedThreadPool(Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors() - 1)), r -> { Thread t = new Thread(r, "428 map read"); t.setDaemon(true); t.setPriority(Thread.NORM_PRIORITY - 1); return t; });

    record Entry(long version, byte[] data) { }
    private record Key(Mapa mapa, String dimension, int level, int x, int z) { }

    private static final Map<Key, Entry> TILES = new LinkedHashMap<>(256, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Key, MapTileCache.Entry> eldest) { return size() > MAX_TILES; }
    };
    /**
     * Teselas del mapa de cliente ya leídas por el hilo de escritura (solo se tocan desde él): las que se guardan una y
     * otra vez al explorar, sobre todo las alejadas, no se releen ni se descomprimen en cada guardado.
     */
    private static final Map<Key, Editing> EDITING = new LinkedHashMap<>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Key, Editing> eldest) { return size() > 64; }
    };
    private record Editing(MapPainter.Columns cols, long version) { }
    /** Teselas buscadas en disco que no estaban, para no volver a buscarlas. */
    private static final Set<Key> MISSING = new HashSet<>();
    /** Dimensiones (Mapa|dimensión real) cuya carpeta se está borrando: lo que queda en disco ya no vale. */
    private static final Map<String, Integer> WIPING = new java.util.HashMap<>();
    /** Sube en cada borrado y cada herencia: las lecturas que empezaron antes no se usan. */
    private static int epoch;
    /** La última herencia mandada al hilo de escritura: las lecturas pedidas después esperan a que termine. */
    private static Future<?> inheriting = CompletableFuture.completedFuture(null);
    /** Las lecturas lo comparten; mover una carpeta lo quiere entero (Windows no mueve una con ficheros abiertos). */
    private static final ReadWriteLock MOVING = new ReentrantReadWriteLock();
    private MapTileCache() { }

    private static Path dir(Mapa mapa, String dimension) { return mapa.carpeta().resolve(dimension.replace(':', '_').replace('#', '_')); }

    private static String wipeId(Mapa mapa, String dimension) { return mapa.carpeta() + "|" + MapPainter.realDimension(dimension); }

    private static boolean wiping(Key k) { return WIPING.containsKey(wipeId(k.mapa, k.dimension)); }

    private static Path file(Key k) { return dir(k.mapa, k.dimension).resolve(k.level + "." + k.x + "." + k.z + ".bin"); }

    /**
     * Donde guardaba antes sus teselas el mapa de cliente (carpeta aparte). Ahora cliente y servidor comparten tesela;
     * lo de antes se sigue leyendo cuando la compartida aún no existe, sin versión (en modo servidor se comprueba).
     */
    private static Path legacyFile(Key k) {
        if (k.dimension.indexOf('#') >= 0) return null;
        return dir(k.mapa, k.dimension + ClientMapStore.LEGACY_SUFFIX).resolve(k.level + "." + k.x + "." + k.z + ".bin");
    }

    /**
     * Lee un fichero de tesela; {@code null} si no está o no vale. Las de un formato anterior salen con versión 0, como
     * desactualizadas: en modo servidor se vuelven a pedir y, mientras, se ve lo que había.
     */
    static Entry readFile(Path f) {
        if (f == null || !Files.isRegularFile(f)) return null;
        try (DataInputStream in = new DataInputStream(Files.newInputStream(f))) {
            int magic = in.readInt(), format = magic & 0xFFFF;
            if (magic == MAGIC) { long v = in.readLong(); return new Entry(v, in.readAllBytes()); }
            if ((magic & 0xFFFF0000) == MAGIC_PREFIX && format >= OLDEST_FORMAT && format < MapPainter.FORMAT) { in.readLong(); return new Entry(0, in.readAllBytes()); }
        } catch (IOException ignored) { }
        return null;
    }

    /** La tesela compartida o, si aún no existe, la que guardó antes el mapa de cliente (sin versión). */
    private static Entry readStored(Key k) {
        Entry e = readFile(file(k));
        if (e != null) return e;
        Entry old = readFile(legacyFile(k));
        return old != null ? new Entry(0, old.data()) : null;
    }

    /**
     * Da al Mapa de la conexión el antiguo que le toque, si aún no existe. Se llama en cuanto se sabe cuál es, desde el
     * hilo del juego. Va en orden con las escrituras: lo pendiente de la conexión anterior se guarda antes de mover.
     */
    static void inherit(Conexion conexion) {
        Set<Mapa> origins = Set.copyOf(conexion.origenes());
        if (origins.isEmpty()) return;
        // Lo que se sabía de esas carpetas deja de valer, también lo que se esté leyendo ahora.
        epoch++;
        TILES.keySet().removeIf(k -> origins.contains(k.mapa));
        MISSING.removeIf(k -> k.mapa.equals(conexion.mapa()) || origins.contains(k.mapa));
        inheriting = IO.submit(() -> {
            EDITING.keySet().removeIf(k -> k.mapa.equals(conexion.mapa()) || origins.contains(k.mapa));
            MOVING.writeLock().lock();
            try { conexion.heredar(); }
            catch (IOException | RuntimeException e) { Carpet428.LOGGER.warn("No se ha podido mover el mapa antiguo; este servidor empieza con uno vacío", e); }
            finally { MOVING.writeLock().unlock(); }
        });
    }

    /** Lee del disco en el hilo de lectura, cuando haya terminado {@code before}. */
    private static <T> T afterInheriting(Future<?> before, Supplier<T> read) {
        try { before.get(); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); return null; }
        catch (ExecutionException e) { return null; }
        MOVING.readLock().lock();
        try { return read.get(); } finally { MOVING.readLock().unlock(); }
    }

    /**
     * Busca la tesela (en memoria o en disco), la prepara con {@code work} en otro hilo y entrega las dos cosas a
     * {@code done} en el hilo del juego; {@code null, null} si no está. Si ya se sabe que no está, contesta al momento.
     */
    static <T> void read(Mapa mapa, String dimension, int level, int x, int z, Function<Entry, T> work, BiConsumer<Entry, T> done) {
        Key key = new Key(mapa, dimension, level, x, z);
        Entry memory = TILES.get(key);
        if (memory == null && (MISSING.contains(key) || wiping(key))) { done.accept(null, null); return; }
        int ep = epoch; Future<?> before = inheriting;
        READ.execute(() -> {
            Entry e = memory != null ? memory : afterInheriting(before, () -> readStored(key));
            T result = null;
            if (e != null) { try { result = work.apply(e); } catch (RuntimeException ignored) { } }
            Entry entry = e; T prepared = result;
            Minecraft.getInstance().execute(() -> {
                if (ep != epoch && memory == null) { done.accept(null, null); return; } // se borró o se movió mientras se leía
                if (entry == null) { if (!TILES.containsKey(key)) MISSING.add(key); done.accept(null, null); return; }
                if (memory == null && !TILES.containsKey(key)) TILES.put(key, entry);
                done.accept(entry, prepared);
            });
        });
    }

    /** Versión guardada de la tesela (0 si no está) sin cargarla entera; llega a {@code done} en el hilo del juego. */
    static void storedVersion(Mapa mapa, String dimension, int level, int x, int z, java.util.function.LongConsumer done) {
        Key key = new Key(mapa, dimension, level, x, z);
        Entry e = TILES.get(key);
        if (e != null) { done.accept(e.version()); return; }
        if (MISSING.contains(key) || wiping(key)) { done.accept(0); return; }
        Path f = file(key); int ep = epoch; Future<?> before = inheriting;
        READ.execute(() -> {
            Long v = afterInheriting(before, () -> {
                if (Files.isRegularFile(f)) {
                    try (DataInputStream in = new DataInputStream(Files.newInputStream(f))) { if (in.readInt() == MAGIC) return in.readLong(); } catch (IOException ignored) { }
                }
                return 0L;
            });
            long result = v != null ? v : 0;
            Minecraft.getInstance().execute(() -> done.accept(ep == epoch ? result : 0));
        });
    }

    static void put(Mapa mapa, String dimension, int level, int x, int z, long version, byte[] data) { put(mapa, dimension, level, x, z, version, data, true); }

    /** Con {@code memory} falso (descarga de fondo) solo va a disco: no echa de memoria lo que usa el mapa abierto. */
    static void put(Mapa mapa, String dimension, int level, int x, int z, long version, byte[] data, boolean memory) {
        Key key = new Key(mapa, dimension, level, x, z);
        if (memory || TILES.containsKey(key)) TILES.put(key, new Entry(version, data));
        MISSING.remove(key);
        MapPrefetcher.stored(mapa, dimension, level, x, z, version);
        Path f = file(key);
        IO.execute(() -> {
            // Se descomprime aquí (no en el hilo del juego) para mezclarla con lo guardado.
            MapPainter.Columns cols;
            try { cols = smp.carpet428.exploration.MapTiles.decode(data); } catch (RuntimeException ex) { cols = null; }
            if (cols == null) return;
            // Lo que el servidor no tiene y el cliente sí pintó se queda: una tesela del servidor nunca deja negro lo guardado.
            Editing ed = EDITING.get(key);
            MapPainter.Columns old = ed != null ? ed.cols() : null;
            if (old == null) {
                Entry stored = readStored(key);
                if (stored != null) try { old = smp.carpet428.exploration.MapTiles.decode(stored.data()); } catch (RuntimeException ignored) { }
            }
            byte[] out = data;
            if (old != null && fillMissing(cols, old)) out = smp.carpet428.exploration.MapTiles.encode(cols);
            EDITING.put(key, new Editing(cols, version));
            try {
                Files.createDirectories(f.getParent());
                Path tmp = f.resolveSibling(f.getFileName() + ".tmp");
                try (DataOutputStream o = new DataOutputStream(Files.newOutputStream(tmp))) { o.writeInt(MAGIC); o.writeLong(version); o.write(out); }
                Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ignored) { }
            if (out != data) {
                byte[] merged = out;
                Minecraft.getInstance().execute(() -> { if (TILES.containsKey(key)) TILES.put(key, new Entry(version, merged)); });
            }
        });
    }

    /**
     * Rellena en {@code dst} los píxeles que no tiene con los de {@code from} (lo que el servidor no ha explorado pero el
     * cliente sí vio). Devuelve si cambió algo.
     */
    static boolean fillMissing(MapPainter.Columns dst, MapPainter.Columns from) {
        if (from.size != dst.size) return false;
        boolean changed = false;
        for (int i = 0; i < dst.flags.length; i++) {
            if ((dst.flags[i] & MapPainter.PRESENT) != 0 || (from.flags[i] & MapPainter.PRESENT) == 0) continue;
            dst.colors[i] = from.colors[i]; dst.heights[i] = from.heights[i]; dst.flags[i] = from.flags[i];
            changed = true;
        }
        return changed;
    }

    /**
     * Lee la tesela de disco (o una vacía), la cambia con {@code merge} y la vuelve a guardar, todo en el hilo de
     * escritura: así dos cambios seguidos de la misma tesela no se pisan. Si {@code merge} dice que nada cambió, no se
     * escribe ni se avisa. {@code done} recibe el resultado en el hilo del juego. La versión del servidor que tuviera se
     * conserva: en modo servidor solo se vuelve a pedir si cambió allí.
     */
    static void update(Mapa mapa, String dimension, int level, int x, int z, java.util.function.Predicate<MapPainter.Columns> merge, java.util.function.Consumer<MapPainter.Columns> done) {
        Key key = new Key(mapa, dimension, level, x, z);
        MISSING.remove(key);
        Path f = file(key);
        IO.execute(() -> {
            Editing ed = EDITING.get(key);
            MapPainter.Columns current = ed != null ? ed.cols() : null;
            long version = ed != null ? ed.version() : 0;
            if (ed == null) {
                Entry stored = readStored(key);
                if (stored != null) {
                    try { current = smp.carpet428.exploration.MapTiles.decode(stored.data()); version = stored.version(); } catch (RuntimeException ignored) { }
                }
            }
            if (current == null) { current = new MapPainter.Columns(smp.carpet428.exploration.MapTiles.SIZE); version = 0; }
            // Se cambia una copia: la anterior puede estar ya en pantalla.
            MapPainter.Columns cols = MapTileLayer.copy(current);
            if (!merge.test(cols)) { EDITING.put(key, new Editing(current, version)); return; }
            EDITING.put(key, new Editing(cols, version));
            long v = version;
            byte[] data = smp.carpet428.exploration.MapTiles.encode(cols);
            try {
                Files.createDirectories(f.getParent());
                Path tmp = f.resolveSibling(f.getFileName() + ".tmp");
                try (DataOutputStream out = new DataOutputStream(Files.newOutputStream(tmp))) { out.writeInt(MAGIC); out.writeLong(v); out.write(data); }
                Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ignored) { }
            MapPainter.Columns result = cols;
            Minecraft.getInstance().execute(() -> {
                if (TILES.containsKey(key)) TILES.put(key, new Entry(v, data));
                MISSING.remove(key);
                done.accept(result);
            });
        });
    }

    /** Suelta las teselas que el hilo de escritura tenía leídas (al salir del mundo o cambiar de dimensión). */
    static void releaseEdits() { IO.execute(EDITING::clear); }

    /** Olvida todo lo de una dimensión (con y sin techo, en el Nether), en memoria y en disco. */
    static void removeDimension(Mapa mapa, String dimension) {
        String real = MapPainter.realDimension(dimension);
        TILES.keySet().removeIf(k -> k.mapa.equals(mapa) && MapPainter.realDimension(k.dimension).equals(real));
        MISSING.removeIf(k -> k.mapa.equals(mapa) && MapPainter.realDimension(k.dimension).equals(real));
        java.util.List<Path> dirs = java.util.List.of(dir(mapa, real), dir(mapa, real + MapPainter.ROOF));
        // Hasta que acabe el borrado no se lee nada del disco de esta dimensión (saldrían teselas viejas dadas por buenas).
        String id = wipeId(mapa, real);
        epoch++; WIPING.merge(id, 1, Integer::sum);
        MapPrefetcher.forget(real);
        IO.execute(() -> {
            EDITING.keySet().removeIf(k -> k.mapa.equals(mapa) && MapPainter.realDimension(k.dimension).equals(real));
            for (Path d : dirs) {
                if (!Files.isDirectory(d)) continue;
                try (Stream<Path> paths = Files.walk(d)) { for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p); } catch (IOException ignored) { }
            }
            Minecraft.getInstance().execute(() -> WIPING.computeIfPresent(id, (k, n) -> n > 1 ? n - 1 : null));
        });
    }
}
