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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.world.level.storage.LevelResource;
import smp.carpet428.exploration.MapPainter;

/**
 * Teselas del mapa ya recibidas: en memoria y en disco ({@code .minecraft/carpet428/map-cache}), separadas por servidor
 * o mundo. Al abrir el mapa salen al momento; al servidor solo se le piden las que tienen otra versión.
 */
final class MapTileCache {
    private static final int MAX_TILES = 1024;
    private static final int MAGIC = 0x428C0000 | MapPainter.FORMAT;
    /** Escrituras y borrados, en orden. */
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "428 map cache"); t.setDaemon(true); return t; });
    /** Lecturas (y su descompresión), en paralelo y sin esperar a que terminen las escrituras: lo que se ve sale antes. */
    private static final ExecutorService READ = Executors.newFixedThreadPool(Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors() - 1)), r -> { Thread t = new Thread(r, "428 map read"); t.setDaemon(true); t.setPriority(Thread.NORM_PRIORITY - 1); return t; });

    record Entry(long version, byte[] data) { }
    private record Key(String world, String dimension, int level, int x, int z) { }

    private static final Map<Key, Entry> TILES = new LinkedHashMap<>(256, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Key, MapTileCache.Entry> eldest) { return size() > MAX_TILES; }
    };
    /** Teselas buscadas en disco que no estaban, para no volver a buscarlas. */
    private static final Set<Key> MISSING = new HashSet<>();
    /** Dimensiones (mundo|dimensión real) cuya carpeta se está borrando: lo que queda en disco ya no vale. */
    private static final Map<String, Integer> WIPING = new java.util.HashMap<>();
    /** Sube en cada borrado: las lecturas que empezaron antes no se usan. */
    private static int epoch;
    /** Para el HUD de depuración: trabajos esperando en cada hilo y lecturas hechas. */
    private static final java.util.concurrent.atomic.AtomicInteger readsPending = new java.util.concurrent.atomic.AtomicInteger(), writesPending = new java.util.concurrent.atomic.AtomicInteger();
    private static long diskReads, diskHits, memoryHits;

    static String debugLine() {
        long bytes = 0; for (Entry e : TILES.values()) bytes += e.data().length;
        return String.format("Caché: memoria %d/%d (%.1f MB) · leídas de memoria %d, de disco %d/%d · E/S en cola %d/%d%s",
            TILES.size(), MAX_TILES, bytes / 1048576.0, memoryHits, diskHits, diskReads, readsPending.get(), writesPending.get(), WIPING.isEmpty() ? "" : " · §cborrando§r");
    }

    private MapTileCache() { }

    /** Servidor (dirección) o mundo de un jugador (carpeta) en el que se está jugando. */
    private static String world() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getSingleplayerServer() != null) return "sp:" + mc.getSingleplayerServer().getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        ServerData server = mc.getCurrentServer();
        return server != null ? "mp:" + server.ip : "?";
    }

    private static Path dir(String world, String dimension) {
        long h = 0xcbf29ce484222325L; for (char ch : world.toCharArray()) { h ^= ch; h *= 0x100000001b3L; }
        return Minecraft.getInstance().gameDirectory.toPath().resolve("carpet428/map-cache").resolve(Long.toHexString(h)).resolve(dimension.replace(':', '_').replace('#', '_'));
    }

    private static String wipeId(String world, String dimension) { return world + "|" + MapPainter.realDimension(dimension); }

    private static boolean wiping(Key k) { return WIPING.containsKey(wipeId(k.world, k.dimension)); }

    private static Path file(Key k) { return dir(k.world, k.dimension).resolve(k.level + "." + k.x + "." + k.z + ".bin"); }

    /**
     * Busca la tesela (en memoria o en disco), la prepara con {@code work} en otro hilo y entrega las dos cosas a
     * {@code done} en el hilo del juego; {@code null, null} si no está. Si ya se sabe que no está, contesta al momento.
     */
    static <T> void read(String dimension, int level, int x, int z, Function<Entry, T> work, BiConsumer<Entry, T> done) {
        Key key = new Key(world(), dimension, level, x, z);
        Entry memory = TILES.get(key);
        if (memory == null && (MISSING.contains(key) || wiping(key))) { done.accept(null, null); return; }
        if (memory != null) memoryHits++; else diskReads++;
        Path f = file(key); int ep = epoch;
        readsPending.incrementAndGet();
        READ.execute(() -> {
            readsPending.decrementAndGet();
            Entry e = memory;
            if (e == null && Files.isRegularFile(f)) {
                try (DataInputStream in = new DataInputStream(Files.newInputStream(f))) {
                    if (in.readInt() == MAGIC) { long v = in.readLong(); e = new Entry(v, in.readAllBytes()); }
                } catch (IOException ignored) { }
            }
            T result = null;
            if (e != null) { try { result = work.apply(e); } catch (RuntimeException ignored) { } }
            Entry entry = e; T prepared = result;
            Minecraft.getInstance().execute(() -> {
                if (ep != epoch && memory == null) { done.accept(null, null); return; } // se borró mientras se leía
                if (entry == null) { if (!TILES.containsKey(key)) MISSING.add(key); done.accept(null, null); return; }
                if (memory == null) diskHits++;
                if (memory == null && !TILES.containsKey(key)) TILES.put(key, entry);
                done.accept(entry, prepared);
            });
        });
    }

    /** Versión guardada de la tesela (0 si no está) sin cargarla entera; llega a {@code done} en el hilo del juego. */
    static void storedVersion(String dimension, int level, int x, int z, java.util.function.LongConsumer done) {
        Key key = new Key(world(), dimension, level, x, z);
        Entry e = TILES.get(key);
        if (e != null) { done.accept(e.version()); return; }
        if (MISSING.contains(key) || wiping(key)) { done.accept(0); return; }
        Path f = file(key); int ep = epoch;
        READ.execute(() -> {
            long v = 0;
            if (Files.isRegularFile(f)) {
                try (DataInputStream in = new DataInputStream(Files.newInputStream(f))) { if (in.readInt() == MAGIC) v = in.readLong(); } catch (IOException ignored) { }
            }
            long result = v;
            Minecraft.getInstance().execute(() -> done.accept(ep == epoch ? result : 0));
        });
    }

    static void put(String dimension, int level, int x, int z, long version, byte[] data) { put(dimension, level, x, z, version, data, true); }

    /** Con {@code memory} falso (descarga de fondo) solo va a disco: no echa de memoria lo que usa el mapa abierto. */
    static void put(String dimension, int level, int x, int z, long version, byte[] data, boolean memory) {
        Key key = new Key(world(), dimension, level, x, z);
        if (memory || TILES.containsKey(key)) TILES.put(key, new Entry(version, data));
        MISSING.remove(key);
        MapPrefetcher.stored(dimension, level, x, z, version);
        Path f = file(key);
        writesPending.incrementAndGet();
        IO.execute(() -> {
            writesPending.decrementAndGet();
            try {
                Files.createDirectories(f.getParent());
                Path tmp = f.resolveSibling(f.getFileName() + ".tmp");
                try (DataOutputStream out = new DataOutputStream(Files.newOutputStream(tmp))) { out.writeInt(MAGIC); out.writeLong(version); out.write(data); }
                Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ignored) { }
        });
    }

    /** Olvida todo lo de una dimensión (con y sin techo, en el Nether), en memoria y en disco. */
    static void removeDimension(String dimension) {
        String world = world(), real = MapPainter.realDimension(dimension);
        TILES.keySet().removeIf(k -> k.world.equals(world) && MapPainter.realDimension(k.dimension).equals(real));
        MISSING.removeIf(k -> k.world.equals(world) && MapPainter.realDimension(k.dimension).equals(real));
        java.util.List<Path> dirs = java.util.List.of(dir(world, real), dir(world, real + MapPainter.ROOF));
        // Hasta que acabe el borrado no se lee nada del disco de esta dimensión (saldrían teselas viejas dadas por buenas).
        String id = wipeId(world, real);
        epoch++; WIPING.merge(id, 1, Integer::sum);
        MapPrefetcher.forget(real);
        IO.execute(() -> {
            for (Path d : dirs) {
                if (!Files.isDirectory(d)) continue;
                try (Stream<Path> paths = Files.walk(d)) { for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p); } catch (IOException ignored) { }
            }
            Minecraft.getInstance().execute(() -> WIPING.computeIfPresent(id, (k, n) -> n > 1 ? n - 1 : null));
        });
    }
}
