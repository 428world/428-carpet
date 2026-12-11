package smp.carpet428.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import smp.carpet428.finder.ParticlePath;

/**
 * Cofres encontrados por el buscador: caja verde a través de las paredes (como los clusters del perímetro)
 * y una ruta de partículas que va del jugador a los más cercanos esquivando bloques.
 */
public final class ChestGuide {
    private static final int FILL = 0x7CE05A, EDGE = 0xA6FF85;
    private static final int PATHS = 3, PATH_RANGE = 64, MAX_NODES = 12000, WALK_NODES = 20000;
    private static final DustParticleOptions DUST = new DustParticleOptions(0x8CFF6A, 1.1f);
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
        if (age % 2 != 0) return;
        int phase = age / 2;
        for (List<Vec3> route : routes) {
            for (int i = 3; i < route.size(); i++) {
                if ((i + 6 - phase % 6) % 6 != 0) continue;
                Vec3 p = route.get(i);
                level.addParticle(DUST, p.x, p.y, p.z, 0, 0, 0);
            }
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
        for (BlockPos target : near.subList(0, Math.min(PATHS, near.size()))) {
            List<Vec3> points = new ArrayList<>();
            // Andando por el suelo; volando, o si a pie no hay camino, por el aire como antes.
            List<BlockPos> walk = feet == null ? List.of() : ParticlePath.findWalking(passable, supported, feet, target, WALK_NODES, PATH_RANGE + 8);
            if (!walk.isEmpty()) {
                List<BlockPos> s = ParticlePath.smoothWalking(passable, supported, walk);
                Vec3 prev = player.position().add(0, 0.4, 0);
                for (int i = 1; i < s.size(); i++) {
                    Vec3 next = Vec3.atBottomCenterOf(s.get(i)).add(0, 0.4, 0);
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
