package smp.carpet428.client;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import smp.carpet428.exploration.IdentidadServidor.Mapa;
import smp.carpet428.exploration.MapPainter;
import smp.carpet428.exploration.MapTiles;
import smp.carpet428.network.ExplorationMapRegionsPayload;
import smp.carpet428.network.ExplorationMapRegionsRequestPayload;
import smp.carpet428.network.ExplorationMapTilePayload;
import smp.carpet428.network.ExplorationMapTileRequestPayload;
import smp.carpet428.network.ExplorationMapTileUnchangedPayload;

/**
 * Mientras se juega con el mapa cerrado, va bajando poco a poco al disco las teselas de todas las vistas del mapa:
 * primero la dimensión en la que está el jugador, luego el Overworld o el Nether (con y sin techo) y al final el End.
 * Dentro de cada vista, de lejos a cerca de zoom y lo más próximo al jugador primero. Solo pide lo que cambió; al
 * acabar la vuelta espera un poco y empieza otra para seguir al día.
 */
final class MapPrefetcher {
    private static final int MAX_REQUESTS = 16, MAX_DISK_CHECKS = 32, CHECKS_PER_TICK = 64;
    private static final long ASK_TIMEOUT_MS = 15_000, REFRESH_MS = 60_000, REGIONS_RETRY_MS = 10_000;
    private static final String OVERWORLD = "minecraft:overworld", NETHER = "minecraft:the_nether", END = "minecraft:the_end";

    private record Key(String view, int level, int x, int z) { }

    /** Dimensión en la que está el jugador. */
    private static String current;
    /** Mapa al que se está bajando; solo vale mientras {@code current} no es {@code null}. */
    private static Mapa mapa;
    private static List<String> order = List.of();
    private static int active;
    private static boolean filled;
    private static long passDone;
    private static int generation, diskChecks;
    /** Regiones (con su marca) de cada dimensión real, y cuándo se pidieron y recibieron por última vez. */
    private static final Map<String, Map<Long, Long>> stamps = new HashMap<>();
    private static final Map<String, Long> asked = new HashMap<>(), received = new HashMap<>();
    private static final ArrayDeque<Key> queue = new ArrayDeque<>();
    /** Teselas ya comprobadas que hay que pedir, en el mismo orden; esperan a que haya hueco sin frenar las comprobaciones. */
    private static final ArrayDeque<Key> toAsk = new ArrayDeque<>();
    private static final Map<Key, Long> inFlight = new HashMap<>();
    /** Versión que ya hay en disco de cada tesela (para no volver a mirar el disco). */
    private static final Map<Key, Long> known = new HashMap<>();

    private MapPrefetcher() { }

    static void tick(Minecraft mc) {
        String dim = mc.player == null || mc.level == null ? null : mc.level.dimension().identifier().toString();
        // Sin saber aún de qué Mapa se trata no se baja nada.
        Mapa actual = ConexionActual.conexion().mapa();
        if (dim == null || actual == null || !ClientPlayNetworking.canSend(ExplorationMapRegionsRequestPayload.ID) || !DockOverlay428.state().mapFromServer()) { if (current != null) reset(); return; }
        if (current != null && !actual.equals(mapa)) reset();
        mapa = actual;
        if (!dim.equals(current)) { current = dim; order = order(dim); active = 0; filled = false; queue.clear(); toAsk.clear(); }
        if (mc.gui.screen() instanceof ExplorationMapScreen) return; // el mapa abierto pide lo suyo

        long now = System.currentTimeMillis();
        inFlight.values().removeIf(at -> now - at > ASK_TIMEOUT_MS);
        if (active >= order.size()) {
            if (now - passDone < REFRESH_MS) return;
            active = 0; filled = false;
        }
        String view = order.get(active), real = MapPainter.realDimension(view);
        Map<Long, Long> st = stamps.get(real);
        // Las regiones se refrescan al empezar cada vista; a mitad de vuelta llegan solo los avisos de cambios.
        if (st == null || !filled && now - received.getOrDefault(real, 0L) >= REFRESH_MS) {
            if (now - asked.getOrDefault(real, 0L) >= REGIONS_RETRY_MS) { asked.put(real, now); ClientPlayNetworking.send(new ExplorationMapRegionsRequestPayload(real)); }
            return;
        }
        if (!filled) { filled = true; fill(mc, view, st); }

        // Primero se piden las que ya se sabe que faltan; las comprobaciones siguen aunque no haya hueco para pedir,
        // así una tesela lenta del servidor no frena el repaso de todo lo que ya está al día en disco.
        while (!toAsk.isEmpty() && inFlight.size() < MAX_REQUESTS) {
            Key k = toAsk.poll();
            long expected = expected(k);
            Long have = known.get(k);
            if (expected == 0 || inFlight.containsKey(k) || have != null && have == expected) continue;
            ask(k, have == null ? 0 : have, now);
        }
        for (int i = 0; i < CHECKS_PER_TICK && !queue.isEmpty() && diskChecks < MAX_DISK_CHECKS; i++) {
            Key k = queue.poll();
            long expected = expected(k);
            if (expected == 0 || inFlight.containsKey(k)) continue;
            Long have = known.get(k);
            if (have != null && have == expected) continue;
            if (have != null) { toAsk.add(k); continue; }
            int gen = generation; diskChecks++;
            MapTileCache.storedVersion(mapa, k.view, k.level, k.x, k.z, stored -> {
                if (gen != generation) return;
                diskChecks--;
                known.put(k, stored);
                if (stored != expected(k)) toAsk.add(k);
            });
        }
        if (queue.isEmpty() && toAsk.isEmpty() && diskChecks == 0 && inFlight.keySet().stream().noneMatch(k -> k.view.equals(view))) {
            active++; filled = false;
            if (active >= order.size()) passDone = now;
        }
    }

    /** La dimensión del jugador primero; luego Overworld y Nether (primero con techo, que es lo que enseña el mapa de inicio) y el End al final. */
    private static List<String> order(String dim) {
        List<String> out = new ArrayList<>();
        for (String d : List.of(dim, OVERWORLD, NETHER, END)) {
            if (out.contains(d) || !List.of(OVERWORLD, NETHER, END).contains(d)) continue; // el servidor solo da mapa de estas
            if (d.equals(NETHER)) out.add(NETHER + MapPainter.ROOF);
            out.add(d);
        }
        return out;
    }

    private static long expected(Key k) {
        Map<Long, Long> st = stamps.get(MapPainter.realDimension(k.view));
        return st == null ? 0 : MapTiles.version(k.level, k.x, k.z, r -> st.getOrDefault(r, 0L));
    }

    private static void ask(Key k, long have, long now) {
        inFlight.put(k, now);
        ClientPlayNetworking.send(new ExplorationMapTileRequestPayload(k.view, k.level, k.x, k.z, have));
    }

    /** Pone en cola todas las teselas de la vista que tocan alguna región: primero los zooms más lejanos y, dentro de cada uno, lo más cercano al jugador. */
    private static void fill(Minecraft mc, String view, Map<Long, Long> st) {
        queue.clear(); toAsk.clear();
        String real = MapPainter.realDimension(view);
        double scale = real.equals(current) ? 1 : real.equals(NETHER) && current.equals(OVERWORLD) ? 1 / 8.0 : real.equals(OVERWORLD) && current.equals(NETHER) ? 8 : 0;
        double px = mc.player.getX() * scale, pz = mc.player.getZ() * scale;
        for (int level = MapTiles.MAX_LEVEL; level >= 0; level--) {
            int size = MapTiles.blocks(level);
            Set<Key> keys = new LinkedHashSet<>();
            for (long r : st.keySet()) addKeys(keys, view, level, r);
            List<Key> sorted = new ArrayList<>(keys);
            sorted.sort(Comparator.comparingDouble(k -> { double dx = (k.x + 0.5) * size - px, dz = (k.z + 0.5) * size - pz; return dx * dx + dz * dz; }));
            queue.addAll(sorted);
        }
    }

    /** Teselas de un nivel que tocan la región r. */
    private static void addKeys(java.util.Collection<Key> out, String view, int level, long r) {
        int size = MapTiles.blocks(level), bx = MapTiles.unpackX(r) * 512, bz = MapTiles.unpackZ(r) * 512;
        for (int z = Math.floorDiv(bz, size); z <= Math.floorDiv(bz + 511, size); z++)
            for (int x = Math.floorDiv(bx, size); x <= Math.floorDiv(bx + 511, size); x++) out.add(new Key(view, level, x, z));
    }

    /** Olvida todo lo de esta conexión; lo que estuviera en marcha ya no cuenta. */
    static void reset() {
        current = null; mapa = null; order = List.of(); active = 0; filled = false; passDone = 0;
        generation++; diskChecks = 0;
        stamps.clear(); asked.clear(); received.clear();
        queue.clear(); toAsk.clear(); inFlight.clear(); known.clear();
    }

    static void acceptRegions(ExplorationMapRegionsPayload p) {
        if (current == null) return;
        String real = p.dimension();
        Map<Long, Long> st = stamps.get(real);
        if (p.full() || st == null) { st = new HashMap<>(p.regions().length * 2); stamps.put(real, st); received.put(real, System.currentTimeMillis()); }
        for (int i = 0; i < p.regions().length; i++) {
            if (p.stamps()[i] == 0) st.remove(p.regions()[i]); else st.put(p.regions()[i], p.stamps()[i]);
        }
        // Un aviso de cambios a mitad de vuelta solo vuelve a poner en cola las teselas de esas regiones.
        if (p.full() || !filled || active >= order.size()) return;
        String view = order.get(active);
        if (!MapPainter.realDimension(view).equals(real)) return;
        Set<Key> keys = new LinkedHashSet<>();
        for (long r : p.regions()) for (int level = 0; level <= MapTiles.MAX_LEVEL; level++) addKeys(keys, view, level, r);
        keys.removeAll(queue);
        for (Key k : keys) queue.addFirst(k);
    }

    static void accept(ExplorationMapTilePayload p) {
        if (current == null) return;
        Key k = new Key(p.dimension(), p.level(), p.x(), p.z());
        inFlight.remove(k);
        MapTileCache.put(mapa, p.dimension(), k.level, k.x, k.z, p.version(), p.data(), false);
    }

    static void acceptUnchanged(ExplorationMapTileUnchangedPayload p) {
        if (current == null) return;
        Key k = new Key(p.dimension(), p.level(), p.x(), p.z());
        inFlight.remove(k);
        known.put(k, p.version());
    }

    /** Se vació la caché de una dimensión: hay que volver a bajarla entera (si es la vista en curso, desde el principio). */
    static void forget(String real) {
        if (current == null) return;
        known.keySet().removeIf(k -> MapPainter.realDimension(k.view).equals(real));
        if (active < order.size() && MapPainter.realDimension(order.get(active)).equals(real)) filled = false;
        else if (active >= order.size()) passDone = 0;
    }

    /** Cada tesela que se guarda (también las que pide el mapa abierto) ya no hay que volver a pedirla. */
    static void stored(Mapa guardada, String view, int level, int x, int z, long version) {
        if (current != null && guardada.equals(mapa)) known.put(new Key(view, level, x, z), version);
    }
}
