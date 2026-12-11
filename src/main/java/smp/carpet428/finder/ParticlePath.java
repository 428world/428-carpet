package smp.carpet428.finder;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/**
 * Rutas del buscador hasta un cofre, para que las partículas no atraviesen paredes: andando por el suelo
 * ({@link #findWalking}) o, si vas volando, por el aire ({@link #find}, A* en 3D con 26 vecinos). Solo lógica: el
 * mundo entra como predicados.
 */
public final class ParticlePath {
    /** Coste extra de girar en la ruta andando. */
    private static final double TURN = 0.3;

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

    /**
     * Ruta andando: celdas donde están los pies, cada una con pies y cabeza libres y suelo debajo ({@code supported}).
     * Se anda solo en las 4 direcciones (sin diagonales, girar cuesta un poco para que salgan tramos largos), se sube
     * un bloque si hay sitio para la cabeza y se baja hasta 3. Acaba en una celda pegada a un lado del objetivo (entre
     * 1 por debajo y 3 por encima de los pies), desde donde se abre. Vacía si no hay camino.
     */
    public static List<BlockPos> findWalking(Predicate<BlockPos> passable, Predicate<BlockPos> supported, BlockPos start, BlockPos target, int maxNodes, int maxRange) {
        if (!standing(passable, supported, start)) return List.of();
        Map<BlockPos, BlockPos> parent = new HashMap<>();
        Map<BlockPos, Double> cost = new HashMap<>();
        PriorityQueue<Node> open = new PriorityQueue<>();
        cost.put(start, 0.0);
        open.add(new Node(start, 0, manhattan(start, target)));
        int expanded = 0;
        while (!open.isEmpty() && expanded < maxNodes) {
            Node cur = open.poll();
            if (cur.g > cost.getOrDefault(cur.pos, Double.MAX_VALUE)) continue;
            expanded++;
            if (reaches(cur.pos, target)) return rebuild(parent, cur.pos);
            BlockPos from = parent.get(cur.pos);
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                int dx = dir.getStepX(), dz = dir.getStepZ();
                BlockPos n = cur.pos.offset(dx, 0, dz);
                BlockPos next = null;
                boolean turn = from != null && (Integer.signum(cur.pos.getX() - from.getX()) != dx || Integer.signum(cur.pos.getZ() - from.getZ()) != dz);
                double g = cur.g + 1 + (turn ? TURN : 0);
                if (open2(passable, n)) {
                    if (supported.test(n)) next = n;
                    else for (int d = 1; d <= 3; d++) {
                        BlockPos m = n.below(d);
                        if (!passable.test(m)) break;
                        if (supported.test(m)) { next = m; g += 0.5 * d; break; }
                    }
                } else {
                    BlockPos up = n.above();
                    if (open2(passable, up) && passable.test(cur.pos.above(2)) && supported.test(up)) { next = up; g += 0.5; }
                }
                if (next == null || next.equals(target) || Math.abs(next.getX() - start.getX()) > maxRange
                    || Math.abs(next.getY() - start.getY()) > maxRange || Math.abs(next.getZ() - start.getZ()) > maxRange) continue;
                if (g >= cost.getOrDefault(next, Double.MAX_VALUE)) continue;
                cost.put(next, g);
                parent.put(next, cur.pos);
                open.add(new Node(next, g, g + manhattan(next, target)));
            }
        }
        return List.of();
    }

    /** Deja solo las esquinas de la ruta andando: quita los puntos en mitad de un tramo recto a la misma altura. */
    public static List<BlockPos> smoothWalking(List<BlockPos> path) {
        if (path.size() < 3) return path;
        List<BlockPos> out = new ArrayList<>();
        out.add(path.get(0));
        for (int i = 1; i < path.size() - 1; i++) {
            BlockPos a = path.get(i - 1), b = path.get(i), c = path.get(i + 1);
            boolean straight = a.getY() == b.getY() && b.getY() == c.getY()
                && b.getX() - a.getX() == c.getX() - b.getX() && b.getZ() - a.getZ() == c.getZ() - b.getZ();
            if (!straight) out.add(b);
        }
        out.add(path.get(path.size() - 1));
        return out;
    }

    private static int manhattan(BlockPos a, BlockPos b) {
        return Math.abs(a.getX() - b.getX()) + Math.abs(a.getY() - b.getY()) + Math.abs(a.getZ() - b.getZ());
    }

    static boolean standing(Predicate<BlockPos> passable, Predicate<BlockPos> supported, BlockPos feet) {
        return open2(passable, feet) && supported.test(feet);
    }

    /** Pies y cabeza libres. */
    private static boolean open2(Predicate<BlockPos> passable, BlockPos feet) {
        return passable.test(feet) && passable.test(feet.above());
    }

    static boolean reaches(BlockPos feet, BlockPos target) {
        int dy = target.getY() - feet.getY();
        int ax = Math.abs(target.getX() - feet.getX()), az = Math.abs(target.getZ() - feet.getZ());
        return ax + az == 1 && dy >= -1 && dy <= 3;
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
