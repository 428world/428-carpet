package smp.carpet428.finder;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;

/**
 * Ruta por el aire entre dos bloques esquivando lo sólido (A* en 3D, 26 vecinos), para que las partículas
 * del buscador lleguen al cofre sin atravesar paredes. Solo lógica: el mundo entra como {@code passable}.
 */
public final class ParticlePath {
    private ParticlePath() {}

    /**
     * Celdas desde {@code start} hasta una celda libre pegada a {@code target} (incluidas ambas), o lista vacía
     * si no hay camino en {@code maxNodes} expansiones o a más de {@code maxRange} bloques del origen.
     */
    public static List<BlockPos> find(Predicate<BlockPos> passable, BlockPos start, BlockPos target, int maxNodes, int maxRange) {
        if (!passable.test(start)) return List.of();
        Map<BlockPos, BlockPos> parent = new HashMap<>();
        Map<BlockPos, Double> cost = new HashMap<>();
        PriorityQueue<Node> open = new PriorityQueue<>();
        cost.put(start, 0.0);
        open.add(new Node(start, 0, h(start, target)));
        int expanded = 0;
        while (!open.isEmpty() && expanded < maxNodes) {
            Node cur = open.poll();
            if (cur.g > cost.getOrDefault(cur.pos, Double.MAX_VALUE)) continue;
            expanded++;
            if (adjacent(cur.pos, target)) return rebuild(parent, cur.pos);
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dy == 0 && dz == 0) continue;
                BlockPos next = cur.pos.offset(dx, dy, dz);
                if (next.equals(target) || Math.abs(next.getX() - start.getX()) > maxRange
                    || Math.abs(next.getY() - start.getY()) > maxRange || Math.abs(next.getZ() - start.getZ()) > maxRange) continue;
                if (!passable.test(next)) continue;
                // En diagonal no se cuela por esquinas: los pasos por cada eje tienen que estar libres.
                if ((dx != 0 && !passable.test(cur.pos.offset(dx, 0, 0))) || (dy != 0 && !passable.test(cur.pos.offset(0, dy, 0)))
                    || (dz != 0 && !passable.test(cur.pos.offset(0, 0, dz)))) continue;
                double g = cur.g + Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (g >= cost.getOrDefault(next, Double.MAX_VALUE)) continue;
                cost.put(next, g);
                parent.put(next, cur.pos);
                open.add(new Node(next, g, g + h(next, target)));
            }
        }
        return List.of();
    }

    /** Quita los puntos intermedios que se ven en línea recta (muestreo cada 0,25 bloques por centros de celda). */
    public static List<BlockPos> smooth(Predicate<BlockPos> passable, List<BlockPos> path) {
        if (path.size() < 3) return path;
        List<BlockPos> out = new ArrayList<>();
        int i = 0;
        out.add(path.get(0));
        while (i < path.size() - 1) {
            int j = path.size() - 1;
            while (j > i + 1 && !clear(passable, path.get(i), path.get(j))) j--;
            out.add(path.get(j));
            i = j;
        }
        return out;
    }

    static boolean clear(Predicate<BlockPos> passable, BlockPos a, BlockPos b) {
        double ax = a.getX() + .5, ay = a.getY() + .5, az = a.getZ() + .5;
        double dx = b.getX() - a.getX(), dy = b.getY() - a.getY(), dz = b.getZ() - a.getZ();
        int steps = (int) Math.ceil(Math.sqrt(dx * dx + dy * dy + dz * dz) * 4);
        for (int s = 1; s < steps; s++) {
            double t = (double) s / steps;
            if (!passable.test(BlockPos.containing(ax + dx * t, ay + dy * t, az + dz * t))) return false;
        }
        return true;
    }

    static boolean adjacent(BlockPos a, BlockPos target) {
        return a.distManhattan(target) == 1;
    }

    private static double h(BlockPos a, BlockPos b) {
        return Math.sqrt(a.distSqr(b));
    }

    private static List<BlockPos> rebuild(Map<BlockPos, BlockPos> parent, BlockPos end) {
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos p = end; p != null; p = parent.get(p)) out.add(p);
        Collections.reverse(out);
        return out;
    }

    private record Node(BlockPos pos, double g, double f) implements Comparable<Node> {
        @Override
        public int compareTo(Node o) {
            return Double.compare(f, o.f);
        }
    }
}
