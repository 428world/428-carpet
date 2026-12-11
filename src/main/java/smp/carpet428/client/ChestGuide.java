package smp.carpet428.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import smp.carpet428.finder.ParticlePath;

/**
 * Cofres encontrados por el buscador: caja verde a través de las paredes (como los clusters del perímetro), la
 * distancia encima y una ruta (línea con flechas que avanzan, con gizmos) del jugador a los más cercanos.
 */
public final class ChestGuide {
    private static final int FILL = 0x7CE05A, EDGE = 0xA6FF85;
    private static final int PATHS = 3, PATH_RANGE = 64, MAX_NODES = 12000, WALK_NODES = 20000;
    private static final int ROUTE = 0x8CFF6A, ARROW = 0xE8FFD9;
    /** Puntos de la ruta (cada medio bloque) que no se dibujan pegados al jugador. */
    private static final int SKIP = 2;
    /** Separación entre flechas y largo de cada una, en bloques. */
    private static final double ARROW_GAP = 3, ARROW_LEN = 0.9;
    /** Altura de la ruta andando sobre el suelo: un rastro a ras, no a la altura de la cintura. */
    private static final double TRAIL = 0.12;
    private static List<BlockPos> marked = List.of();
    private static List<List<Vec3>> routes = List.of();
    private static int ticks;
    private static int age;

    private ChestGuide() {}

    public static void mark(List<BlockPos> positions, int duration) {
        marked = List.copyOf(positions);
        ticks = duration;
        age = 0;
        routes = List.of();
    }

    public static void clear() {
        marked = List.of();
        routes = List.of();
        ticks = 0;
    }

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(ChestGuide::tick);
    }

    private static void tick(Minecraft client) {
        if (marked.isEmpty()) return;
        ClientLevel level = client.level;
        if (client.player == null || level == null || --ticks < 0) {
            clear();
            return;
        }
        for (BlockPos pos : marked) {
            AABB box = box(level, pos);
            Gizmos.cuboid(box.deflate(0.004), GizmoStyle.fill(0x33000000 | FILL)).setAlwaysOnTop();
            Gizmos.cuboid(box.inflate(0.004), GizmoStyle.stroke(0xF2000000 | EDGE, 2f)).setAlwaysOnTop();
        }
        if (age++ % 10 == 0) routes = computeRoutes(level, client.player);
        Vec3 at = client.player.position();
        for (BlockPos pos : marked) {
            int d = (int) Math.round(Math.sqrt(pos.distToCenterSqr(at)));
            if (d > 3) Gizmos.billboardTextOverBlock(d + " m", pos, 0, 0xFF000000 | EDGE, 0.4f);
        }
        for (int r = 0; r < routes.size(); r++) drawRoute(routes.get(r), r == 0);
    }

    /**
     * Línea continua por el camino (la del cofre más cercano más gruesa) y, encima, flechas que avanzan hacia el
     * cofre. A través de las paredes se ve tenue, para no perderla al doblar una esquina.
     */
    private static void drawRoute(List<Vec3> route, boolean main) {
        if (route.size() < 2) return;
        int solid = main ? 0xFF000000 | ROUTE : 0x99000000 | ROUTE;
        int ghost = main ? 0x50000000 | ROUTE : 0x28000000 | ROUTE;
        float width = main ? 3.5f : 2f;
        for (int i = SKIP; i < route.size() - 1; i++) {
            Gizmos.line(route.get(i), route.get(i + 1), solid, width);
            Gizmos.line(route.get(i), route.get(i + 1), ghost, width * 0.7f).setAlwaysOnTop();
        }
        if (!main) return;
        // Flechas cada ARROW_GAP bloques medidos sobre la ruta, avanzando 0,25 bloques por tick. Cada flecha se queda
        // en su tramo recto: si cae en una esquina, se acorta para no cortarla en diagonal.
        double[] at = new double[route.size()];
        for (int i = SKIP + 1; i < route.size(); i++) at[i] = at[i - 1] + route.get(i - 1).distanceTo(route.get(i));
        for (int i = 0; i <= SKIP; i++) at[i] = 0;
        double total = at[route.size() - 1];
        int seg = SKIP;
        for (double head = ARROW_LEN + (age * 0.25) % ARROW_GAP; head < total; head += ARROW_GAP) {
            while (seg + 1 < route.size() - 1 && at[seg + 1] < head) seg++;
            Vec3 dir = route.get(seg + 1).subtract(route.get(seg)).normalize();
            int first = seg;
            while (first > SKIP && route.get(first).subtract(route.get(first - 1)).normalize().dot(dir) > 0.999) first--;
            double tail = Math.max(head - ARROW_LEN, at[first]);
            if (head - tail < 0.35) continue;
            Gizmos.arrow(along(route, at, seg, tail, first), along(route, at, seg, head, seg), 0xFF000000 | ARROW, 3f).setAlwaysOnTop();
        }
    }

    /** Punto a distancia d de la ruta, buscando su tramo desde el índice from hasta seg. */
    private static Vec3 along(List<Vec3> route, double[] at, int seg, double d, int from) {
        int i = from;
        while (i < seg && at[i + 1] < d) i++;
        double len = at[i + 1] - at[i];
        double t = len <= 0 ? 0 : Math.min(1, Math.max(0, (d - at[i]) / len));
        return route.get(i).lerp(route.get(i + 1), t);
    }

    /** Los dos bloques si es un cofre doble. */
    private static AABB box(ClientLevel level, BlockPos pos) {
        AABB box = new AABB(pos);
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof ChestBlock && state.hasProperty(ChestBlock.TYPE) && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            box = box.minmax(new AABB(pos.relative(ChestBlock.getConnectedDirection(state))));
        }
        return box;
    }

    private static List<List<Vec3>> computeRoutes(ClientLevel level, net.minecraft.client.player.LocalPlayer player) {
        Vec3 eye = player.getEyePosition();
        BlockPos start = BlockPos.containing(eye);
        List<BlockPos> near = new ArrayList<>();
        for (BlockPos p : marked) if (p.closerToCenterThan(eye, PATH_RANGE)) near.add(p);
        near.sort(Comparator.comparingDouble(p -> p.distToCenterSqr(eye)));
        List<List<Vec3>> out = new ArrayList<>();
        java.util.function.Predicate<BlockPos> passable = p -> level.isLoaded(p) && level.getBlockState(p).getCollisionShape(level, p).isEmpty();
        // Se anda si hay suelo debajo o agua (nadando); el cofre de destino cuenta como suelo si estás encima.
        java.util.function.Predicate<BlockPos> supported = p -> level.isLoaded(p.below())
            && (!level.getBlockState(p.below()).getCollisionShape(level, p.below()).isEmpty() || !level.getFluidState(p).isEmpty());
        BlockPos feet = player.getAbilities().flying ? null : ground(passable, supported, player.blockPosition());
        near.removeIf(p -> p.distToCenterSqr(player.position()) < 9); // Ya estás al lado: sin ruta.
        for (BlockPos target : near.subList(0, Math.min(PATHS, near.size()))) {
            List<Vec3> points = new ArrayList<>();
            // Andando por el suelo; volando, o si a pie no hay camino, por el aire como antes.
            List<BlockPos> walk = feet == null ? List.of() : ParticlePath.findWalking(passable, supported, feet, target, WALK_NODES, PATH_RANGE + 8);
            if (!walk.isEmpty()) {
                List<BlockPos> s = ParticlePath.smoothWalking(walk);
                // Por los centros de los bloques, en tramos rectos y giros en ángulo recto.
                Vec3 prev = Vec3.atBottomCenterOf(s.get(0)).add(0, TRAIL, 0);
                for (int i = 1; i < s.size(); i++) {
                    Vec3 next = Vec3.atBottomCenterOf(s.get(i)).add(0, TRAIL, 0);
                    stairs(points, prev, next);
                    prev = next;
                }
                // Hasta la cara del cofre a ras de suelo y luego recto hacia arriba, sin diagonal al centro.
                Vec3 c = Vec3.atCenterOf(target);
                double hx = c.x - prev.x, hz = c.z - prev.z, hd = Math.sqrt(hx * hx + hz * hz);
                double k = hd <= 0.5 ? 0 : 1 - 0.5 / hd;
                Vec3 face = new Vec3(prev.x + hx * k, prev.y, prev.z + hz * k);
                line(points, prev, face);
                line(points, face, new Vec3(face.x, c.y, face.z));
                line(points, new Vec3(face.x, c.y, face.z), c);
                points.add(c);
                out.add(points);
                continue;
            }
            List<BlockPos> cells = ParticlePath.find(passable, start, target, MAX_NODES, PATH_RANGE + 8);
            if (cells.isEmpty()) {
                line(points, eye.add(0, -0.3, 0), Vec3.atCenterOf(target));
            } else {
                List<BlockPos> s = ParticlePath.smooth(passable, cells);
                Vec3 prev = eye.add(0, -0.3, 0);
                for (int i = 1; i < s.size(); i++) {
                    Vec3 next = Vec3.atCenterOf(s.get(i));
                    line(points, prev, next);
                    prev = next;
                }
                line(points, prev, Vec3.atCenterOf(target));
            }
            out.add(points);
        }
        return out;
    }

    /** La celda de los pies en el suelo: la del jugador o, si está saltando o cayendo, hasta 4 por debajo. */
    private static BlockPos ground(java.util.function.Predicate<BlockPos> passable, java.util.function.Predicate<BlockPos> supported, BlockPos at) {
        for (int d = 0; d <= 4; d++) {
            BlockPos p = at.below(d);
            if (!passable.test(p)) return null;
            if (supported.test(p) && passable.test(p.above())) return p;
        }
        return null;
    }

    /**
     * Tramo de la ruta andando. Si cambia de altura (un escalón o una caída, siempre entre celdas vecinas), va recto
     * hasta el borde entre las dos celdas, sube o baja en vertical y sigue recto: escalera, no rampa en diagonal.
     */
    private static void stairs(List<Vec3> out, Vec3 a, Vec3 b) {
        if (Math.abs(a.y - b.y) < 0.01) {
            line(out, a, b);
            return;
        }
        Vec3 edgeA = new Vec3((a.x + b.x) / 2, a.y, (a.z + b.z) / 2);
        Vec3 edgeB = new Vec3(edgeA.x, b.y, edgeA.z);
        line(out, a, edgeA);
        line(out, edgeA, edgeB);
        line(out, edgeB, b);
    }

    /** Puntos cada 0,5 bloques entre a y b (sin repetir b; lo pone el siguiente tramo). */
    private static void line(List<Vec3> out, Vec3 a, Vec3 b) {
        int n = Math.max(1, (int) Math.ceil(a.distanceTo(b) / 0.5));
        for (int i = 0; i < n; i++) out.add(a.lerp(b, (double) i / n));
    }
}
