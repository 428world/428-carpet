package smp.carpet428.client;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;
import smp.carpet428.exploration.IdentidadServidor.Conexion;
import smp.carpet428.exploration.IdentidadServidor.Mapa;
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
 * Como en Xaero's World Map y JourneyMap, el trabajo pesado (descomprimir lo recibido, juntar los chunks locales y
 * calcular el relieve) va en otros hilos; el hilo de render solo sube a la textura lo que ya está listo, con un tope por fotograma.
 */
final class MapTileLayer {
    private static final int S = MapTiles.SIZE;
    private static final long ASK_TIMEOUT_MS = 15_000, REGIONS_RETRY_MS = 10_000;
    private static final int MAX_VIEWS = 320;
    /** Tiempo por fotograma para pintar chunks locales (nuevos o cambiados) y para subir teselas ya preparadas a su textura. */
    private static final long LOCAL_BUDGET_NS = 1_500_000, UPLOAD_BUDGET_NS = 2_000_000;
    /** Teselas preparándose a la vez en otros hilos. */
    private static final int MAX_COMPOSING = 12;
    /** Hilos que descomprimen teselas y calculan su relieve; dejan libres el de render y el del servidor integrado. */
    private static final ExecutorService WORK = Executors.newFixedThreadPool(Math.max(1, Math.min(3, Runtime.getRuntime().availableProcessors() - 2)), r -> { Thread t = new Thread(r, "428 map compose"); t.setDaemon(true); t.setPriority(Thread.NORM_PRIORITY - 1); return t; });

    private record Key(int level, int x, int z) { }
    private record Ask(long expected, long at) { }
    private record Composed(View view, int gen, int[] argb) { }
    private record Decoded(Key key, String dimension, int gen, int seq, long version, byte[] data, MapPainter.Columns cols) { }

    private final class View {
        final Key key;
        MapPainter.Columns base;
        long version;
        TextureResources texture;
        NativeImage pixels;
        Identifier id;
        boolean dirty = true;
        /** Se está preparando en otro hilo: no se manda otra vez hasta que vuelva. */
        boolean composing;
        long used;
        View(Key key, MapPainter.Columns base, long version) { this.key = key; this.base = base; this.version = version; used = System.currentTimeMillis(); }
    }

    private final Minecraft mc = Minecraft.getInstance();
    /** La conexión en la que se abrió el mapa: todo lo que se lee y se guarda desde él va a su Mapa. */
    private final Conexion conexion = ConexionActual.conexion();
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
    /**
     * De dónde sale el mapa ahora (regla mapSource). Las teselas son las mismas en los dos modos, así que al cambiar se
     * queda lo que se ve; en modo servidor solo se piden las que tengan otra versión y se cambian al llegar.
     */
    private boolean fromServer = true;
    /** Teselas del mapa de cliente que se guardaron mientras se leían de disco: lo leído ya es viejo. */
    private final java.util.Set<Key> refreshed = new java.util.HashSet<>();
    private final java.util.Set<Long> visibleRegions = new java.util.LinkedHashSet<>();
    /** Resultados de los otros hilos, que se recogen en el de render. */
    private final ConcurrentLinkedQueue<Composed> composed = new ConcurrentLinkedQueue<>();
    private final ConcurrentLinkedQueue<Decoded> decoded = new ConcurrentLinkedQueue<>();
    private int composing;
    /** Última tesela recibida de cada sitio: si llegan dos seguidas, solo vale la más nueva. */
    private final Map<Key, Integer> decodeSeq = new HashMap<>();

    int pending() { return inFlight.size(); }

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
        if (!fromServer || !p.dimension().equals(dimension)) return; // En modo cliente no entra nada del servidor.
        Key key = new Key(p.level(), p.x(), p.z());
        Ask ask = inFlight.remove(key);
        if (ask != null) settled.put(key, ask.expected);
        // Se descomprime en otro hilo; en el siguiente fotograma se guarda y se enseña.
        int gen = generation, seq = decodeSeq.merge(key, 1, Integer::sum);
        String dim = dimension; byte[] data = p.data(); long version = p.version();
        WORK.execute(() -> {
            MapPainter.Columns cols = null;
            try { cols = MapTiles.decode(data); } catch (RuntimeException ignored) { }
            decoded.add(new Decoded(key, dim, gen, seq, version, data, cols));
        });
    }

    private void applyDecoded() {
        for (Decoded d; (d = decoded.poll()) != null; ) {
            if (closed || d.gen != generation || !Integer.valueOf(d.seq).equals(decodeSeq.get(d.key))) continue;
            decodeSeq.remove(d.key);
            if (d.cols == null) continue;
            MapTileCache.put(conexion.mapa(), d.dimension, d.key.level, d.key.x, d.key.z, d.version, d.data);
            View v = views.get(d.key);
            if (v == null) views.put(d.key, new View(d.key, d.cols, d.version));
            else {
                // Lo que se veía y el servidor no tiene se queda (igual que en lo guardado): sin huecos negros al cambiar.
                MapTileCache.fillMissing(d.cols, v.base);
                v.base = d.cols; v.version = d.version; v.dirty = true;
            }
        }
    }

    void acceptUnchanged(ExplorationMapTileUnchangedPayload p) {
        if (!p.dimension().equals(dimension)) return;
        Key key = new Key(p.level(), p.x(), p.z());
        Ask ask = inFlight.remove(key);
        if (ask != null) settled.put(key, ask.expected);
    }

    /** Pinta el mapa en el rectángulo dado y pide lo que falte (como mucho {@code maxRequests} a la vez). */
    void draw(GuiGraphicsExtractor c, String dim, int l, int t, int r, int b, int cx, int cy, double centerX, double centerZ, double zoom, int maxRequests) {
        if (closed || conexion.mapa() == null) return;
        boolean server = DockOverlay428.state().mapFromServer();
        if (server != fromServer) {
            // Al volver al modo servidor se pregunta otra vez qué ha cambiado allí.
            fromServer = server; inFlight.clear(); settled.clear(); stamps = null; regionsAsked = 0;
            // La vista del techo del Nether solo existe en modo servidor.
            if (dimension != null && !dimension.equals(MapPainter.realDimension(dimension))) release();
        }
        if (!dim.equals(dimension)) { release(); dimension = dim; }
        long now = System.currentTimeMillis();
        if (fromServer && stamps == null && now - regionsAsked >= REGIONS_RETRY_MS) { regionsAsked = now; ClientPlayNetworking.send(new ExplorationMapRegionsRequestPayload(MapPainter.realDimension(dimension))); }
        inFlight.values().removeIf(a -> now - a.at > ASK_TIMEOUT_MS);
        applyDecoded();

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
        visibleRegions.clear();
        for (Key k : fine) for (int rz = MapTiles.minRegion(k.level, k.z); rz <= MapTiles.maxRegion(k.level, k.z); rz++) for (int rx = MapTiles.minRegion(k.level, k.x); rx <= MapTiles.maxRegion(k.level, k.x); rx++) visibleRegions.add(MapTiles.pack(rx, rz));

        // Lo más cercano al centro primero; el nivel alejado antes, que con pocas teselas cubre toda la vista.
        double ccx = centerX, ccz = centerZ;
        wanted.sort(Comparator.<Key>comparingInt(k -> -k.level).thenComparingDouble(k -> Math.abs((k.x + .5) * MapTiles.blocks(k.level) - ccx) + Math.abs((k.z + .5) * MapTiles.blocks(k.level) - ccz)));
        for (Key k : wanted) {
            prepare(k, now, fromServer ? maxRequests : 0);
            // Lo que está a la vista no se suelta, aunque aún no tenga textura (si no, se lee y se suelta sin parar).
            View v = views.get(k); if (v != null) v.used = now;
        }

        // Lo que ya prepararon los otros hilos se sube a la textura (al menos una por fotograma) y se encarga lo siguiente.
        long deadline = System.nanoTime() + UPLOAD_BUDGET_NS;
        boolean first = true;
        for (Composed d; (first || System.nanoTime() < deadline) && (d = composed.poll()) != null; first = false) upload(d);
        for (Key k : wanted) {
            if (composing >= MAX_COMPOSING) break;
            View v = views.get(k);
            if (v != null && v.dirty && !v.composing) compose(v, local);
        }

        for (Key k : wanted) {
            View v = views.get(k); if (v == null || v.texture == null) continue;
            v.used = now;
            int size = MapTiles.blocks(k.level);
            int x = (int) Math.floor(cx + (k.x * (double) size - centerX) * zoom), y = (int) Math.floor(cy + (k.z * (double) size - centerZ) * zoom);
            int x2 = (int) Math.ceil(cx + ((k.x + 1) * (double) size - centerX) * zoom), y2 = (int) Math.ceil(cy + ((k.z + 1) * (double) size - centerZ) * zoom);
            c.blit(GuiPipeline.TEXTURED, v.id, x, y, 0, 0, x2 - x, y2 - y, S, S, S, S);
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
        if (!checked.contains(k)) {
            // Primero lo guardado en el cliente (aunque esté viejo): se lee y descomprime en otros hilos y se enseña ya.
            // Mientras tanto no se pide al servidor; al llegar, si su versión no vale, se pide y se cambia al recibirla.
            if (diskLoading.putIfAbsent(k, true) == null) readDisk(k);
            if (!checked.contains(k)) return;
            v = views.get(k);
        }
        if (maxRequests == 0) {
            // Mapa solo de cliente: lo que hubiera en la caché y, encima, los chunks que tiene cargados el cliente.
            if (v == null) views.put(k, new View(k, new MapPainter.Columns(S), 0));
            return;
        }
        if (stamps == null) return;
        Map<Long, Long> st = stamps;
        long expected = MapTiles.version(k.level, k.x, k.z, r -> st.getOrDefault(r, 0L));
        if (expected == 0) {
            // El servidor no tiene nada aquí: se queda lo que haya pintado el cliente (nunca se borra a negro).
            if (v == null) views.put(k, new View(k, new MapPainter.Columns(S), 0));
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

    /** Lee la tesela guardada (la misma para los dos modos: lo que manda el servidor y lo que pinta el cliente). */
    private void readDisk(Key k) {
        String dim = fromServer ? dimension : MapPainter.realDimension(dimension);
        int gen = generation;
        MapTileCache.read(conexion.mapa(), dim, k.level, k.x, k.z, e -> MapTiles.decode(e.data()), (e, cols) -> onDisk(gen, k, e, cols));
    }
    private void onDisk(int gen, Key k, MapTileCache.Entry e, MapPainter.Columns cols) {
        if (closed || gen != generation) return;
        diskLoading.remove(k);
        if (refreshed.remove(k)) return; // Se vuelve a leer en el siguiente fotograma.
        checked.add(k);
        if (e == null || cols == null) return;
        View v = views.get(k);
        if (v == null) views.put(k, new View(k, cols, e.version()));
        else { v.base = cols; v.version = e.version(); v.dirty = true; }
    }

    /** Manda a otro hilo unir la base con los chunks locales y calcular el relieve. */
    private void compose(View v, boolean local) {
        MapPainter.Columns base = v.base;
        List<Map.Entry<Long, MapPainter.Columns>> locals = local ? localChunks(v.key) : List.of();
        int level = v.key.level, tx = v.key.x, tz = v.key.z, gen = generation;
        v.dirty = false; v.composing = true; composing++;
        WORK.execute(() -> {
            int[] argb = null;
            try {
                MapPainter.Columns cols = base;
                if (!locals.isEmpty()) { cols = copy(base); for (var e : locals) ClientMapStore.overlay(cols, level, tx, tz, e.getKey(), e.getValue()); }
                argb = MapPainter.relief(cols, 1 << level);
            } catch (RuntimeException ignored) { }
            composed.add(new Composed(v, gen, argb));
        });
    }

    /**
     * Chunks locales que caen en la tesela. En las teselas cercanas se miran sus posiciones (64 en el nivel 0); en las
     * alejadas, que abarcan más chunks de los que hay cargados, se recorren los cargados.
     */
    private static List<Map.Entry<Long, MapPainter.Columns>> localChunks(Key k) {
        Map<Long, LocalMapChunks.Entry> all = LocalMapChunks.chunks();
        if (all.isEmpty()) return List.of();
        int span = MapTiles.blocks(k.level) >> 4, cx0 = k.x * span, cz0 = k.z * span;
        List<Map.Entry<Long, MapPainter.Columns>> out = new ArrayList<>();
        if ((long) span * span < all.size()) {
            for (int dz = 0; dz < span; dz++) for (int dx = 0; dx < span; dx++) {
                long key = MapTiles.pack(cx0 + dx, cz0 + dz);
                LocalMapChunks.Entry e = all.get(key);
                if (e != null) out.add(Map.entry(key, e.cols));
            }
        } else {
            for (var e : all.entrySet()) {
                int cx = MapTiles.unpackX(e.getKey()) - cx0, cz = MapTiles.unpackZ(e.getKey()) - cz0;
                if (cx >= 0 && cz >= 0 && cx < span && cz < span) out.add(Map.entry(e.getKey(), e.getValue().cols));
            }
        }
        return out;
    }

    /** Sube a la textura una tesela que ya preparó otro hilo. */
    private void upload(Composed d) {
        if (closed || d.gen != generation) return;
        composing--;
        View v = d.view; v.composing = false;
        if (d.argb == null || views.get(v.key) != v) return;
        int[] argb = d.argb;
        if (v.texture == null) {
            v.pixels = new NativeImage(S, S, false);
            v.texture = TextureResources.from2dImage(() -> "carpet428-map", v.pixels);
            v.id = Identifier.fromNamespaceAndPath("carpet428", "map/" + dimension.replace(':', '_').replace('#', '_') + "/" + v.key.level + "/" + v.key.x + "_" + v.key.z);
            mc.getTextureManager().registerProvider(v.id, new ExternalTextureProvider(v.texture));
        }
        NativeImage img = v.pixels;
        for (int z = 0; z < S; z++) for (int x = 0; x < S; x++) img.setPixel(x, z, argb[z * S + x]);
        img.writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(), v.texture.texture());
    }

    static MapPainter.Columns copy(MapPainter.Columns c) {
        MapPainter.Columns out = new MapPainter.Columns(c.size);
        System.arraycopy(c.colors, 0, out.colors, 0, c.colors.length);
        System.arraycopy(c.heights, 0, out.heights, 0, c.heights.length);
        System.arraycopy(c.flags, 0, out.flags, 0, c.flags.length);
        return out;
    }

    /** El cliente guardó lo que pintó en una tesela: si está en pantalla se cambia su base por la nueva (en los dos modos). */
    void clientTileSaved(Mapa mapa, String cacheDim, int level, int x, int z, MapPainter.Columns cols) {
        if (dimension == null || !cacheDim.equals(dimension) || !mapa.equals(conexion.mapa())) return;
        Key k = new Key(level, x, z);
        View v = views.get(k);
        if (v != null) { v.base = cols; v.dirty = true; return; }
        if (diskLoading.containsKey(k)) refreshed.add(k);
        checked.remove(k);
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
            drop(v);
        }
    }

    /** Quita la textura de la tesela: el gestor de texturas ya no la cierra, se cierra aquí. */
    private void drop(View v) {
        if (v.id != null) mc.getTextureManager().release(v.id);
        if (v.texture != null) v.texture.close();
        if (v.pixels != null) v.pixels.close();
        v.id = null; v.texture = null; v.pixels = null;
    }

    /** Olvida lo de la dimensión actual (también la caché) para volver a pedirlo todo. */
    void forgetDimension() {
        if (dimension != null) MapTileCache.removeDimension(conexion.mapa(), dimension);
        String d = dimension; release(); dimension = d;
    }

    /** Libera las texturas y empieza de cero (cambio de dimensión o mapa cerrado). */
    void release() {
        for (View v : views.values()) drop(v);
        views.clear(); inFlight.clear(); settled.clear(); diskLoading.clear(); checked.clear(); visibleRegions.clear(); refreshed.clear();
        composed.clear(); decoded.clear(); decodeSeq.clear(); composing = 0;
        generation++;
        stamps = null; regionsAsked = 0; dimension = null;
    }

    void close() { release(); closed = true; }
}
