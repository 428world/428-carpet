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
    /** Puntos de la ruta (cada medio bloque) que no se dibujan pegados al jugador, y separación entre flechas. */
    private static final int SKIP = 2, ARROW_GAP = 6;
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
        // Flecha de 1 bloque cada 3, desplazándose medio bloque cada 2 ticks.
        int phase = (age / 2) % ARROW_GAP;
        for (int i = SKIP + phase; i + 2 < route.size(); i += ARROW_GAP) {
            Gizmos.arrow(route.get(i), route.get(i + 2), 0xFF000000 | ARROW, 3f).setAlwaysOnTop();
        }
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
                List<BlockPos> s = ParticlePath.smoothWalking(passable, supported, walk);
                Vec3 prev = player.position().add(0, TRAIL, 0);
                for (int i = 1; i < s.size(); i++) {
                    Vec3 next = Vec3.atBottomCenterOf(s.get(i)).add(0, TRAIL, 0);
                    line(points, prev, next);
                    prev = next;
                }
                line(points, prev, Vec3.atCenterOf(target));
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

    /** Puntos cada 0,5 bloques entre a y b (sin repetir b; lo pone el siguiente tramo). */
    private static void line(List<Vec3> out, Vec3 a, Vec3 b) {
        int n = Math.max(1, (int) Math.ceil(a.distanceTo(b) / 0.5));
        for (int i = 0; i < n; i++) out.add(a.lerp(b, (double) i / n));
    }
}
