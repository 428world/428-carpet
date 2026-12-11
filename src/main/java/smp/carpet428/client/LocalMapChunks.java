package smp.carpet428.client;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import smp.carpet428.exploration.MapPainter;
import smp.carpet428.exploration.MapTiles;

/**
 * Los chunks que el propio cliente tiene cargados se pintan aquí, sin pedir nada al servidor: es lo que el jugador
 * tiene alrededor y lo que más cambia. En el mapa tapan a lo que manda el servidor (que solo sabe lo guardado en disco).
 */
final class LocalMapChunks {
    /** Un chunk descargado se sigue enseñando este rato, hasta que el servidor lo haya guardado y avisado. */
    private static final long KEEP_UNLOADED_MS = 60_000;
    /** Tiempo por tick para pintar chunks recién llegados con el mapa cerrado. */
    private static final long TICK_BUDGET_NS = 1_000_000;

    static final class Entry {
        final MapPainter.Columns cols;
        long unloadedAt;
        Entry(MapPainter.Columns cols) { this.cols = cols; }
    }

    private static final Map<Long, Entry> CHUNKS = new HashMap<>();
    private static final Set<Long> LOADED = new LinkedHashSet<>();
    private static final ArrayDeque<Long> FRESH = new ArrayDeque<>();
    private static final List<Long> CHANGED = new ArrayList<>();
    private static List<Long> ring = List.of();
    private static int ringPos;
    private static ClientLevel level;
    private static String dimension;
    /** Sube cada vez que se vacía todo (cambio de mundo o dimensión), para que el mapa lo repinte. */
    private static int epoch;

    private LocalMapChunks() { }

    static void onLoad(ClientLevel l, LevelChunk chunk) {
        check(l);
        long key = key(chunk);
        if (LOADED.add(key)) FRESH.add(key);
        Entry e = CHUNKS.get(key); if (e != null) e.unloadedAt = 0;
    }

    static void onUnload(ClientLevel l, LevelChunk chunk) {
        if (l != level) return;
        long key = key(chunk);
        LOADED.remove(key);
        Entry e = CHUNKS.get(key); if (e != null) e.unloadedAt = System.currentTimeMillis();
    }

    /** Con el mapa cerrado solo se pintan los recién llegados, poco a poco. */
    static void tick(Minecraft mc) {
        check(mc.level);
        if (level == null) return;
        long deadline = System.nanoTime() + TICK_BUDGET_NS;
        while (!FRESH.isEmpty() && System.nanoTime() < deadline) paint(FRESH.poll());
        long now = System.currentTimeMillis();
        CHUNKS.entrySet().removeIf(e -> {
            boolean expired = e.getValue().unloadedAt != 0 && now - e.getValue().unloadedAt > KEEP_UNLOADED_MS;
            if (expired) CHANGED.add(e.getKey());
            return expired;
        });
    }

    /** Con el mapa abierto: los nuevos primero y luego se repasan todos en rueda, para ver cambios de bloques. */
    static void refresh(long budgetNs) {
        if (level == null) return;
        long deadline = System.nanoTime() + budgetNs;
        while (!FRESH.isEmpty() && System.nanoTime() < deadline) paint(FRESH.poll());
        while (System.nanoTime() < deadline) {
            if (ringPos >= ring.size()) { ring = new ArrayList<>(LOADED); ringPos = 0; if (ring.isEmpty()) return; }
            paint(ring.get(ringPos++));
            if (ringPos >= ring.size()) return; // Una vuelta por fotograma como mucho.
        }
    }

    private static void paint(long key) {
        if (level == null || !LOADED.contains(key)) return;
        LevelChunk chunk = level.getChunkSource().getChunk(MapTiles.unpackX(key), MapTiles.unpackZ(key), ChunkStatus.FULL, false);
        if (chunk == null) return;
        MapPainter.Columns cols = new MapPainter.Columns(16);
        MapPainter.paint(MapPainter.live(chunk), dimension, cols, 0, 0);
        Entry old = CHUNKS.get(key);
        if (old != null && Arrays.equals(old.cols.colors, cols.colors) && Arrays.equals(old.cols.heights, cols.heights) && Arrays.equals(old.cols.flags, cols.flags)) return;
        CHUNKS.put(key, new Entry(cols));
        CHANGED.add(key);
    }

    private static void check(ClientLevel l) {
        if (l == level) return;
        reset();
        level = l;
        dimension = l == null ? null : l.dimension().identifier().toString();
    }

    static void reset() {
        CHUNKS.clear(); LOADED.clear(); FRESH.clear(); CHANGED.clear(); ring = List.of(); ringPos = 0;
        level = null; dimension = null; epoch++;
    }

    private static long key(LevelChunk chunk) { return MapTiles.pack(chunk.getPos().getMinBlockX() >> 4, chunk.getPos().getMinBlockZ() >> 4); }

    static String dimension() { return dimension; }
    static int epoch() { return epoch; }
    static Map<Long, Entry> chunks() { return CHUNKS; }

    /** Chunks cuyo dibujo cambió desde la última llamada. */
    static List<Long> drainChanged() {
        if (CHANGED.isEmpty()) return List.of();
        List<Long> out = new ArrayList<>(CHANGED); CHANGED.clear(); return out;
    }
}
