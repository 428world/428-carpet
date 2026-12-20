package smp.carpet428.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import smp.carpet428.exploration.IdentidadServidor.Conexion;
import smp.carpet428.exploration.IdentidadServidor.Mapa;
import smp.carpet428.exploration.MapPainter;
import smp.carpet428.exploration.MapTiles;

/**
 * Mapa guardado por el propio cliente (regla mapSource en client), como los minimapas: cada chunk que el cliente pinta se
 * copia en las teselas de todos los niveles y se guarda en disco, separado por Mapa, para siempre.
 * Las teselas son las mismas que las que manda el servidor: cada chunk pintado se copia encima de lo que hubiera.
 */
final class ClientMapStore {
    /** Carpeta aparte donde guardaba antes sus teselas; solo se lee, para no perder lo ya explorado. */
    static final String LEGACY_SUFFIX = "#cliente";
    /** Cada cuánto se escriben los chunks pendientes. */
    private static final long FLUSH_MS = 2_000;
    /**
     * Chunks que esperan como mucho mientras no se sabe de qué Mapa son. El spawn llega antes que los chunks, así que solo
     * se alcanza en un servidor que nunca lo mande: ahí no hay Mapa, y se sueltan los más viejos para no llenar la memoria.
     */
    private static final int MAX_WAITING = 8192;

    private record Pending(Conexion conexion, String dimension) { }

    /** Chunks pintados y aún sin guardar, por la conexión en la que se pintaron y dimensión. Las columnas no cambian una vez pintadas. */
    private static final Map<Pending, Map<Long, MapPainter.Columns>> PENDING = new LinkedHashMap<>();
    private static long lastFlush;

    private ClientMapStore() { }

    /** Dimensión con la que se guardan en la caché las teselas del mapa de cliente (la misma que las del servidor). */
    static String cacheDimension(String dimension) { return MapPainter.realDimension(dimension); }

    static void chunkPainted(Conexion conexion, String dimension, long chunk, MapPainter.Columns cols) {
        Map<Long, MapPainter.Columns> chunks = PENDING.computeIfAbsent(new Pending(conexion, dimension), k -> new LinkedHashMap<>());
        chunks.put(chunk, cols);
        if (conexion.mapa() == null && chunks.size() > MAX_WAITING) chunks.remove(chunks.keySet().iterator().next());
    }

    static void tick() {
        long now = System.currentTimeMillis();
        if (now - lastFlush < FLUSH_MS) return;
        lastFlush = now;
        flush();
    }

    /**
     * Escribe ya todo lo pendiente (también al salir del mundo), cada cosa en el Mapa de su conexión. Lo de la conexión en
     * curso espera en memoria mientras no se sepa cuál es; si ya acabó sin saberse, se descarta.
     */
    static void flush() {
        if (PENDING.isEmpty()) return;
        for (var it = PENDING.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            Mapa mapa = e.getKey().conexion().mapa();
            if (mapa == null && e.getKey().conexion() == ConexionActual.conexion()) continue;
            it.remove();
            if (mapa == null) continue;
            String dim = cacheDimension(e.getKey().dimension());
            Map<Long, MapPainter.Columns> chunks = e.getValue();
            for (int level = 0; level <= MapTiles.MAX_LEVEL; level++) {
                int size = MapTiles.blocks(level);
                Map<Long, List<Map.Entry<Long, MapPainter.Columns>>> byTile = new HashMap<>();
                for (var c : chunks.entrySet()) {
                    int bx = MapTiles.unpackX(c.getKey()) * 16, bz = MapTiles.unpackZ(c.getKey()) * 16;
                    byTile.computeIfAbsent(MapTiles.pack(Math.floorDiv(bx, size), Math.floorDiv(bz, size)), k -> new ArrayList<>()).add(c);
                }
                int lv = level;
                for (var t : byTile.entrySet()) {
                    int tx = MapTiles.unpackX(t.getKey()), tz = MapTiles.unpackZ(t.getKey());
                    List<Map.Entry<Long, MapPainter.Columns>> list = t.getValue();
                    MapTileCache.update(mapa, dim, lv, tx, tz, cols -> {
                        boolean changed = false;
                        for (var c : list) changed |= overlay(cols, lv, tx, tz, c.getKey(), c.getValue());
                        return changed;
                    }, cols -> {
                        if (Minecraft.getInstance().gui.screen() instanceof ExplorationMapScreen screen) screen.clientTileSaved(mapa, dim, lv, tx, tz, cols);
                    });
                }
            }
        }
    }

    /** Guarda lo pendiente y suelta la memoria del guardado (al salir del mundo o cambiar de dimensión). */
    static void close() {
        flush();
        MapTileCache.releaseEdits();
    }

    /**
     * Copia un chunk (16×16 columnas) en la tesela {@code (level, tx, tz)}, tomando el píxel central de cada bloque de
     * 2^level. Devuelve si cambió algo: lo que ya estaba igual no se vuelve a escribir en disco.
     */
    static boolean overlay(MapPainter.Columns dst, int level, int tx, int tz, long chunk, MapPainter.Columns src) {
        int step = 1 << level, size = MapTiles.blocks(level), x0 = tx * size, z0 = tz * size, off = step / 2, S = MapTiles.SIZE;
        int bx = MapTiles.unpackX(chunk) * 16, bz = MapTiles.unpackZ(chunk) * 16;
        if (bx + 16 <= x0 || bz + 16 <= z0 || bx >= x0 + size || bz >= z0 + size) return false;
        boolean changed = false;
        for (int lz = 0; lz < 16; lz++) {
            int dz = bz + lz - z0 - off; if (dz < 0 || dz % step != 0 || dz / step >= S) continue;
            for (int lx = 0; lx < 16; lx++) {
                int dx = bx + lx - x0 - off; if (dx < 0 || dx % step != 0 || dx / step >= S) continue;
                int si = lz * 16 + lx; if ((src.flags[si] & MapPainter.PRESENT) == 0) continue;
                int di = (dz / step) * S + dx / step;
                if (dst.colors[di] == src.colors[si] && dst.heights[di] == src.heights[si] && dst.flags[di] == src.flags[si]) continue;
                dst.colors[di] = src.colors[si]; dst.heights[di] = src.heights[si]; dst.flags[di] = src.flags[si];
                changed = true;
            }
        }
        return changed;
    }
}
