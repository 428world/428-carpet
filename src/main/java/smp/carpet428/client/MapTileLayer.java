package smp.carpet428.client;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import smp.carpet428.exploration.MapPainter;
import smp.carpet428.exploration.MapTiles;
import smp.carpet428.network.ExplorationMapRegionsPayload;
import smp.carpet428.network.ExplorationMapRegionsRequestPayload;
import smp.carpet428.network.ExplorationMapTilePayload;
import smp.carpet428.network.ExplorationMapTileRequestPayload;
import smp.carpet428.network.ExplorationMapTileUnchangedPayload;

/**
 * Capa de teselas del mapa. Elige el nivel de detalle según el zoom, enseña lo que haya en la caché, pide al servidor
 * solo las teselas cuya versión (calculada con las marcas de los .mca) no tiene, y encima pinta los chunks que el
 * cliente tiene cargados. Debajo se dibuja un nivel más alejado para que nunca se vea el hueco mientras carga.
 */
final class MapTileLayer {
    private static final int S = MapTiles.SIZE;
    private static final long ASK_TIMEOUT_MS = 15_000, REGIONS_RETRY_MS = 10_000;
    private static final int MAX_VIEWS = 320;
    /** Tiempo por fotograma para pintar chunks locales y para recomponer teselas. */
    private static final long LOCAL_BUDGET_NS = 3_000_000, COMPOSE_BUDGET_NS = 4_000_000;

    private record Key(int level, int x, int z) { }
    private record Ask(long expected, long at) { }

    private final class View {
        final Key key;
        MapPainter.Columns base;
        long version;
        DynamicTexture texture;
        Identifier id;
        boolean dirty = true;
        long used;
        View(Key key, MapPainter.Columns base, long version) { this.key = key; this.base = base; this.version = version; }
    }

    private final Minecraft mc = Minecraft.getInstance();
    private final Map<Key, View> views = new HashMap<>();
    private final Map<Key, Ask> inFlight = new HashMap<>();
    /** Versión esperada con la que el servidor ya contestó: no se vuelve a pedir hasta que cambie. */
    private final Map<Key, Long> settled = new HashMap<>();
    private final Map<Key, Boolean> diskLoading = new HashMap<>();
    /** Teselas ya buscadas en la caché del cliente (estuvieran o no). */
    private final java.util.Set<Key> checked = new java.util.HashSet<>();
    /** Sube al cambiar de dimensión o cerrar: las lecturas de antes ya no valen. */
    private int generation;
    private Map<Long, Long> stamps;
    private long regionsAsked;
    private String dimension;
    private int localEpoch = -1;
    private boolean closed;
    private final java.util.Set<Long> visibleRegions = new java.util.LinkedHashSet<>();

    int pending() { return inFlight.size(); }

    // Para el HUD de depuración.
    private int lastLevel, lastWanted, received, unchangedCount;
    private long receivedBytes;

    String debugLine(int maxRequests) {
        return String.format("Mapa abierto: nivel %d · visibles %d · pidiendo %d/%d · disco %d · bajadas %d (%.1f MB) · iguales %d",
            lastLevel, lastWanted, inFlight.size(), maxRequests, diskLoading.size(), received, receivedBytes / 1048576.0, unchangedCount);
    }

    /** Regiones que se ven ahora mismo (para «recargar lo visible»). */
    java.util.Set<Long> visibleRegions() { return visibleRegions; }

    void acceptRegions(ExplorationMapRegionsPayload p) {
        if (dimension == null || !p.dimension().equals(MapPainter.realDimension(dimension))) return;
        if (p.full() || stamps == null) stamps = new HashMap<>(p.regions().length * 2);
        for (int i = 0; i < p.regions().length; i++) {
            if (p.stamps()[i] == 0) stamps.remove(p.regions()[i]); else stamps.put(p.regions()[i], p.stamps()[i]);
        }
    }

    void accept(ExplorationMapTilePayload p) {
        if (!p.dimension().equals(dimension)) return;
        Key key = new Key(p.level(), p.x(), p.z());
        Ask ask = inFlight.remove(key);
        if (ask != null) settled.put(key, ask.expected);
        received++; receivedBytes += p.data().length;
        MapPainter.Columns cols = MapTiles.decode(p.data());
        if (cols == null) return;
        MapTileCache.put(dimension, key.level, key.x, key.z, p.version(), p.data());
        View v = views.get(key);
        if (v == null) views.put(key, new View(key, cols, p.version()));
        else { v.base = cols; v.version = p.version(); v.dirty = true; }
    }

    void acceptUnchanged(ExplorationMapTileUnchangedPayload p) {
        if (!p.dimension().equals(dimension)) return;
        Key key = new Key(p.level(), p.x(), p.z());
        Ask ask = inFlight.remove(key);
        if (ask != null) settled.put(key, ask.expected);
        unchangedCount++;
    }

    /** Pinta el mapa en el rectángulo dado y pide lo que falte (como mucho {@code maxRequests} a la vez). */
    void draw(GuiGraphicsExtractor c, String dim, int l, int t, int r, int b, int cx, int cy, double centerX, double centerZ, double zoom, int maxRequests) {
        if (!dim.equals(dimension)) { release(); dimension = dim; }
        long now = System.currentTimeMillis();
        if (stamps == null && now - regionsAsked >= REGIONS_RETRY_MS) { regionsAsked = now; ClientPlayNetworking.send(new ExplorationMapRegionsRequestPayload(MapPainter.realDimension(dimension))); }
        inFlight.values().removeIf(a -> now - a.at > ASK_TIMEOUT_MS);

        boolean local = dimension.equals(LocalMapChunks.dimension());
        if (local) LocalMapChunks.refresh(LOCAL_BUDGET_NS);
        if (LocalMapChunks.epoch() != localEpoch) { localEpoch = LocalMapChunks.epoch(); views.values().forEach(v -> v.dirty = true); }
        for (long chunk : LocalMapChunks.drainChanged()) markChunk(chunk);

        int level = Math.max(0, Math.min(MapTiles.MAX_LEVEL, (int) Math.floor(-Math.log(zoom) / Math.log(2))));
        int coarse = Math.min(MapTiles.MAX_LEVEL, level + 2);
        double minX = centerX + (l - cx) / zoom, maxX = centerX + (r - cx) / zoom, minZ = centerZ + (t - cy) / zoom, maxZ = centerZ + (b - cy) / zoom;

        List<Key> wanted = new ArrayList<>();
        if (coarse != level) wanted.addAll(visible(coarse, minX, maxX, minZ, maxZ));
        List<Key> fine = visible(level, minX, maxX, minZ, maxZ);
        wanted.addAll(fine);
        lastLevel = level; lastWanted = wanted.size();
        visibleRegions.clear();
        for (Key k : fine) for (int rz = MapTiles.minRegion(k.level, k.z); rz <= MapTiles.maxRegion(k.level, k.z); rz++) for (int rx = MapTiles.minRegion(k.level, k.x); rx <= MapTiles.maxRegion(k.level, k.x); rx++) visibleRegions.add(MapTiles.pack(rx, rz));

        // Lo más cercano al centro primero; el nivel alejado antes, que con pocas teselas cubre toda la vista.
        double ccx = centerX, ccz = centerZ;
        wanted.sort(Comparator.<Key>comparingInt(k -> -k.level).thenComparingDouble(k -> Math.abs((k.x + .5) * MapTiles.blocks(k.level) - ccx) + Math.abs((k.z + .5) * MapTiles.blocks(k.level) - ccz)));
        for (Key k : wanted) prepare(k, now, maxRequests);

        long deadline = System.nanoTime() + COMPOSE_BUDGET_NS;
        for (Key k : wanted) {
            View v = views.get(k);
            if (v != null && (v.dirty || v.texture == null) && (v.texture == null || System.nanoTime() < deadline)) compose(v, local);
        }

        for (Key k : wanted) {
            View v = views.get(k); if (v == null || v.texture == null) continue;
            v.used = now;
            int size = MapTiles.blocks(k.level);
            int x = (int) Math.floor(cx + (k.x * (double) size - centerX) * zoom), y = (int) Math.floor(cy + (k.z * (double) size - centerZ) * zoom);
            int x2 = (int) Math.ceil(cx + ((k.x + 1) * (double) size - centerX) * zoom), y2 = (int) Math.ceil(cy + ((k.z + 1) * (double) size - centerZ) * zoom);
            c.blit(RenderPipelines.GUI_TEXTURED, v.id, x, y, 0, 0, x2 - x, y2 - y, S, S, S, S);
        }
        evict(now);
    }

    private static List<Key> visible(int level, double minX, double maxX, double minZ, double maxZ) {
        int size = MapTiles.blocks(level); List<Key> out = new ArrayList<>();
        for (int z = (int) Math.floor(minZ / size); z <= (int) Math.floor(maxZ / size); z++) for (int x = (int) Math.floor(minX / size); x <= (int) Math.floor(maxX / size); x++) out.add(new Key(level, x, z));
        return out;
    }

    /** Asegura que la tesela esté en pantalla (caché o vacía) y la pide al servidor si su versión cambió. */
    private void prepare(Key k, long now, int maxRequests) {
        View v = views.get(k);
        if (v == null && !checked.contains(k)) {
            // Primero lo guardado en el cliente (aunque esté viejo): se lee y descomprime en otros hilos y se enseña ya.
            // Mientras tanto no se pide al servidor; al llegar, si su versión no vale, se pide y se cambia al recibirla.
            if (diskLoading.putIfAbsent(k, true) == null) {
                int gen = generation;
                MapTileCache.read(dimension, k.level, k.x, k.z, e -> MapTiles.decode(e.data()), (e, cols) -> onDisk(gen, k, e, cols));
            }
            if (!checked.contains(k)) return;
            v = views.get(k);
        }
        if (stamps == null) return;
        Map<Long, Long> st = stamps;
        long expected = MapTiles.version(k.level, k.x, k.z, r -> st.getOrDefault(r, 0L));
        if (expected == 0) {
            // Nada guardado aquí: tesela vacía (los chunks del cliente se pintan encima igual).
            if (v == null) views.put(k, new View(k, new MapPainter.Columns(S), 0));
            else if (v.version != 0) { v.base = new MapPainter.Columns(S); v.version = 0; v.dirty = true; }
            return;
        }
        if (v != null && v.version == expected) return;
        Long done = settled.get(k);
        if (done != null && done == expected) return;
        Ask ask = inFlight.get(k);
        if (ask != null && ask.expected == expected) return;
        if (inFlight.size() >= maxRequests) return;
        inFlight.put(k, new Ask(expected, now));
        ClientPlayNetworking.send(new ExplorationMapTileRequestPayload(dimension, k.level, k.x, k.z, v != null ? v.version : 0));
    }

    private void onDisk(int gen, Key k, MapTileCache.Entry e, MapPainter.Columns cols) {
        if (closed || gen != generation) return;
        diskLoading.remove(k); checked.add(k);
        if (e != null && cols != null && !views.containsKey(k)) views.put(k, new View(k, cols, e.version()));
    }

    /** Une lo del servidor con los chunks locales, aplica el relieve y lo sube a la textura. */
    private void compose(View v, boolean local) {
        MapPainter.Columns cols = v.base;
        int step = 1 << v.key.level, size = MapTiles.blocks(v.key.level), x0 = v.key.x * size, z0 = v.key.z * size, off = step / 2;
        if (local) {
            boolean copied = false;
            for (var e : LocalMapChunks.chunks().entrySet()) {
                int bx = MapTiles.unpackX(e.getKey()) * 16, bz = MapTiles.unpackZ(e.getKey()) * 16;
                if (bx + 16 <= x0 || bz + 16 <= z0 || bx >= x0 + size || bz >= z0 + size) continue;
                if (!copied) { cols = copy(v.base); copied = true; }
                MapPainter.Columns src = e.getValue().cols;
                for (int lz = 0; lz < 16; lz++) {
                    int dz = bz + lz - z0 - off; if (dz < 0 || dz % step != 0 || dz / step >= S) continue;
                    for (int lx = 0; lx < 16; lx++) {
                        int dx = bx + lx - x0 - off; if (dx < 0 || dx % step != 0 || dx / step >= S) continue;
                        int si = lz * 16 + lx; if ((src.flags[si] & MapPainter.PRESENT) == 0) continue;
                        int di = (dz / step) * S + dx / step;
                        cols.colors[di] = src.colors[si]; cols.heights[di] = src.heights[si]; cols.flags[di] = src.flags[si];
                    }
                }
            }
        }
        int[] argb = MapPainter.relief(cols, step);
        if (v.texture == null) {
            v.texture = new DynamicTexture(() -> "carpet428-map", new NativeImage(S, S, false));
            v.id = Identifier.fromNamespaceAndPath("carpet428", "map/" + dimension.replace(':', '_').replace('#', '_') + "/" + v.key.level + "/" + v.key.x + "_" + v.key.z);
            mc.getTextureManager().register(v.id, v.texture);
        }
        NativeImage img = v.texture.getPixels();
        if (img == null) return;
        for (int z = 0; z < S; z++) for (int x = 0; x < S; x++) img.setPixel(x, z, argb[z * S + x]);
        v.texture.upload();
        v.dirty = false;
    }

    private static MapPainter.Columns copy(MapPainter.Columns c) {
        MapPainter.Columns out = new MapPainter.Columns(c.size);
        System.arraycopy(c.colors, 0, out.colors, 0, c.colors.length);
        System.arraycopy(c.heights, 0, out.heights, 0, c.heights.length);
        System.arraycopy(c.flags, 0, out.flags, 0, c.flags.length);
        return out;
    }

    /** Un chunk local cambió: se recomponen las teselas de cada nivel que lo contienen. */
    private void markChunk(long chunk) {
        int bx = MapTiles.unpackX(chunk) * 16, bz = MapTiles.unpackZ(chunk) * 16;
        for (int level = 0; level <= MapTiles.MAX_LEVEL; level++) {
            int size = MapTiles.blocks(level);
            View v = views.get(new Key(level, Math.floorDiv(bx, size), Math.floorDiv(bz, size)));
            if (v != null) v.dirty = true;
        }
    }

    private void evict(long now) {
        if (views.size() <= MAX_VIEWS) return;
        List<View> old = new ArrayList<>(views.values());
        old.sort(Comparator.comparingLong(v -> v.used));
        for (int i = 0; i < old.size() - MAX_VIEWS; i++) {
            View v = old.get(i); if (now - v.used < 2_000) break;
            views.remove(v.key); checked.remove(v.key);
            if (v.id != null) mc.getTextureManager().release(v.id);
        }
    }

    /** Olvida lo de la dimensión actual (también la caché) para volver a pedirlo todo. */
    void forgetDimension() {
        if (dimension != null) MapTileCache.removeDimension(dimension);
        String d = dimension; release(); dimension = d;
    }

    /** Libera las texturas y empieza de cero (cambio de dimensión o mapa cerrado). */
    void release() {
        for (View v : views.values()) if (v.id != null) mc.getTextureManager().release(v.id);
        views.clear(); inFlight.clear(); settled.clear(); diskLoading.clear(); checked.clear(); visibleRegions.clear();
        generation++;
        stamps = null; regionsAsked = 0; dimension = null;
    }

    void close() { release(); closed = true; }
}
