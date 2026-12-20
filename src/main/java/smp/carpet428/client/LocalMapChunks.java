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
import smp.carpet428.exploration.IdentidadServidor;
import smp.carpet428.exploration.MapPainter;
import smp.carpet428.exploration.MapTiles;

/**
 * Los chunks que el propio cliente tiene cargados se pintan aquí, sin pedir nada al servidor: es lo que el jugador
 * tiene alrededor y lo que más cambia. En el mapa tapan a lo que manda el servidor (que solo sabe lo guardado en disco).
 */
public final class LocalMapChunks {
    /** Un chunk descargado se sigue enseñando este rato, hasta que el servidor lo haya guardado y avisado. */
    private static final long KEEP_UNLOADED_MS = 60_000;
    /** Tiempo por tick para pintar chunks recién llegados con el mapa cerrado. */
    private static final long TICK_BUDGET_NS = 1_000_000;
    /** Con el mapa de cliente cerrado, tiempo por tick para repintar los chunks donde cambiaron bloques. */
    private static final long CLIENT_DIRTY_BUDGET_NS = 300_000;
    /**
     * Repaso lento de todos los cargados por si algún cambio no avisó (luz, datos de chunk que llegan de nuevo…).
     * Los cambios normales de bloques llegan por {@link #blockChanged} y no esperan a esta rueda.
     */
    private static final long RING_BUDGET_NS = 150_000;

    /** Al dejar un nivel (otro servidor, otra dimensión o salir), tiempo como mucho para pintar lo que quedaba pendiente. */
    private static final long LEAVE_BUDGET_NS = 100_000_000;

    static final class Entry {
        final MapPainter.Columns cols;
        long unloadedAt;
        Entry(MapPainter.Columns cols) { this.cols = cols; }
    }

    private static final Map<Long, Entry> CHUNKS = new HashMap<>();
    private static final Set<Long> LOADED = new LinkedHashSet<>();
    private static final ArrayDeque<Long> FRESH = new ArrayDeque<>();
    /** Chunks cargados en los que cambió algún bloque desde que se pintaron. */
    private static final Set<Long> DIRTY = new LinkedHashSet<>();
    private static final List<Long> CHANGED = new ArrayList<>();
    /** Chunks ya mandados a guardar en el mapa de cliente en esta dimensión. */
    private static final Set<Long> STORED = new java.util.HashSet<>();
    private static List<Long> ring = List.of();
    private static int ringPos;
    private static ClientLevel level;
    private static String dimension;
    /** La conexión del nivel que se está pintando: lo que se pinte en él va a su Mapa. */
    private static IdentidadServidor.Conexion conexion;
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
        LOADED.remove(key); DIRTY.remove(key);
        Entry e = CHUNKS.get(key); if (e != null) e.unloadedAt = System.currentTimeMillis();
    }

    /** Cambió un bloque en el cliente: se repinta su chunk en el siguiente fotograma con mapa (o tick, en modo cliente). */
    public static void blockChanged(ClientLevel l, int chunkX, int chunkZ) {
        if (l != level) return;
        long key = MapTiles.pack(chunkX, chunkZ);
        if (LOADED.contains(key)) DIRTY.add(key);
    }

    /** Con el mapa cerrado solo se pintan los recién llegados, poco a poco. */
    static void tick(Minecraft mc) {
        check(mc.level);
        if (level == null) return;
        long deadline = System.nanoTime() + TICK_BUDGET_NS;
        while (!FRESH.isEmpty() && System.nanoTime() < deadline) paint(FRESH.poll());
        // Mapa de cliente: también se repasan los cargados para guardar los bloques que cambien con el mapa cerrado.
        if (!DockOverlay428.state().mapFromServer() && !(mc.gui.screen() instanceof ExplorationMapScreen)) refresh(CLIENT_DIRTY_BUDGET_NS);
        // Lo que se pinta se guarda en los dos modos, para que el mapa de cliente siga al día y sirva de imagen en el de servidor.
        ClientMapStore.tick();
        long now = System.currentTimeMillis();
        CHUNKS.entrySet().removeIf(e -> {
            boolean expired = e.getValue().unloadedAt != 0 && now - e.getValue().unloadedAt > KEEP_UNLOADED_MS;
            if (expired) CHANGED.add(e.getKey());
            return expired;
        });
    }

    /**
     * Los nuevos primero, luego los que cambiaron (avisados por {@link #blockChanged}) y, con un tope pequeño, la rueda
     * de repaso. Antes se repasaban todos los cargados en cada fotograma, que con mucha distancia de renderizado costaba ~3 ms.
     */
    static void refresh(long budgetNs) {
        if (level == null) return;
        long deadline = System.nanoTime() + budgetNs;
        paintPending(deadline);
        deadline = Math.min(deadline, System.nanoTime() + RING_BUDGET_NS);
        while (System.nanoTime() < deadline) {
            if (ringPos >= ring.size()) { ring = new ArrayList<>(LOADED); ringPos = 0; if (ring.isEmpty()) return; }
            paint(ring.get(ringPos++));
            if (ringPos >= ring.size()) return; // Una vuelta por fotograma como mucho.
        }
    }

    /** Pinta los nuevos y luego los que cambiaron, hasta {@code deadline}. */
    private static void paintPending(long deadline) {
        while (!FRESH.isEmpty() && System.nanoTime() < deadline) paint(FRESH.poll());
        for (var it = DIRTY.iterator(); it.hasNext() && System.nanoTime() < deadline; ) { long k = it.next(); it.remove(); paint(k); }
    }

    private static void paint(long key) {
        if (level == null || !LOADED.contains(key)) return;
        LevelChunk chunk = level.getChunkSource().getChunk(MapTiles.unpackX(key), MapTiles.unpackZ(key), ChunkStatus.FULL, false);
        if (chunk == null) return;
        MapPainter.Columns cols = new MapPainter.Columns(16);
        MapPainter.paint(MapPainter.live(chunk), dimension, cols, 0, 0);
        Entry old = CHUNKS.get(key);
        boolean same = old != null && Arrays.equals(old.cols.colors, cols.colors) && Arrays.equals(old.cols.heights, cols.heights) && Arrays.equals(old.cols.flags, cols.flags);
        boolean unstored = STORED.add(key);
        if (!same || unstored) ClientMapStore.chunkPainted(conexion, dimension, key, same ? old.cols : cols);
        if (same) return;
        CHUNKS.put(key, new Entry(cols));
        CHANGED.add(key);
    }

    private static void check(ClientLevel l) {
        if (l == level) return;
        reset();
        level = l;
        dimension = l == null ? null : l.dimension().identifier().toString();
        conexion = l == null ? null : ConexionActual.conexion();
    }

    /**
     * Guarda y olvida el nivel que se estaba pintando. El juego ya lo ha soltado, pero no vacía sus chunks, así que los que
     * quedaban por pintar aún se pueden leer. Sin Mapa no se pintan: no habría dónde guardarlos.
     */
    static void reset() {
        if (level != null && conexion.mapa() != null) paintPending(System.nanoTime() + LEAVE_BUDGET_NS);
        ClientMapStore.close();
        CHUNKS.clear(); LOADED.clear(); FRESH.clear(); DIRTY.clear(); CHANGED.clear(); STORED.clear(); ring = List.of(); ringPos = 0;
        level = null; dimension = null; conexion = null; epoch++;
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
