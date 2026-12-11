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
import java.util.function.Consumer;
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
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "428 map cache"); t.setDaemon(true); return t; });

    record Entry(long version, byte[] data) { }
    private record Key(String world, String dimension, int level, int x, int z) { }

    private static final Map<Key, Entry> TILES = new LinkedHashMap<>(256, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Key, MapTileCache.Entry> eldest) { return size() > MAX_TILES; }
    };
    /** Teselas ya buscadas en disco (estén o no), para no leer el disco dos veces. */
    private static final Set<Key> TRIED = new HashSet<>();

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
        return Minecraft.getInstance().gameDirectory.toPath().resolve("carpet428/map-cache").resolve(Long.toHexString(h)).resolve(dimension.replace(':', '_'));
    }

    private static Path file(Key k) { return dir(k.world, k.dimension).resolve(k.level + "." + k.x + "." + k.z + ".bin"); }

    static Entry get(String dimension, int level, int x, int z) { return TILES.get(new Key(world(), dimension, level, x, z)); }

    /** Busca la tesela en disco una sola vez; si está, llega a {@code done} en el hilo del juego. Devuelve false si ya se buscó. */
    static boolean load(String dimension, int level, int x, int z, Consumer<Entry> done) {
        Key key = new Key(world(), dimension, level, x, z);
        if (TILES.containsKey(key) || !TRIED.add(key)) return false;
        Path f = file(key);
        IO.execute(() -> {
            Entry e = null;
            if (Files.isRegularFile(f)) {
                try (DataInputStream in = new DataInputStream(Files.newInputStream(f))) {
                    if (in.readInt() == MAGIC) { long v = in.readLong(); e = new Entry(v, in.readAllBytes()); }
                } catch (IOException ignored) { }
            }
            Entry result = e;
            Minecraft.getInstance().execute(() -> {
                if (result != null && !TILES.containsKey(key)) TILES.put(key, result);
                done.accept(result);
            });
        });
        return true;
    }

    static void put(String dimension, int level, int x, int z, long version, byte[] data) {
        Key key = new Key(world(), dimension, level, x, z);
        TILES.put(key, new Entry(version, data)); TRIED.add(key);
        Path f = file(key);
        IO.execute(() -> {
            try {
                Files.createDirectories(f.getParent());
                Path tmp = f.resolveSibling(f.getFileName() + ".tmp");
                try (DataOutputStream out = new DataOutputStream(Files.newOutputStream(tmp))) { out.writeInt(MAGIC); out.writeLong(version); out.write(data); }
                Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ignored) { }
        });
    }

    /** Olvida todo lo de una dimensión, en memoria y en disco. */
    static void removeDimension(String dimension) {
        String world = world();
        TILES.keySet().removeIf(k -> k.world.equals(world) && k.dimension.equals(dimension));
        TRIED.removeIf(k -> k.world.equals(world) && k.dimension.equals(dimension));
        Path d = dir(world, dimension);
        IO.execute(() -> {
            if (!Files.isDirectory(d)) return;
            try (Stream<Path> paths = Files.walk(d)) { for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p); } catch (IOException ignored) { }
        });
    }
}
