package smp.carpet428.client;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.phys.AABB;
import smp.carpet428.perimeters.BlockCluster;
import smp.carpet428.perimeters.Perimeter;

/**
 * Dibuja a través de las paredes las cajas de los clusters de perímetro elegidos.
 * Usa los gizmos de vanilla: se emiten cada tick dentro del colector del cliente y se pintan siempre encima.
 */
public final class PerimeterGuide {
    private static final Map<String, BlockCluster> SELECTED = new LinkedHashMap<>();

    private PerimeterGuide() {}

    public static void selectAll(List<BlockCluster> clusters) {
        SELECTED.clear();
        for (BlockCluster c : clusters) {
            SELECTED.put(c.key(), c);
        }
    }

    public static void toggle(BlockCluster c) {
        String k = c.key();
        if (SELECTED.containsKey(k)) {
            SELECTED.remove(k);
        } else {
            SELECTED.put(k, c);
        }
    }

    public static boolean isSelected(BlockCluster c) {
        return SELECTED.containsKey(c.key());
    }

    public static void clear() {
        SELECTED.clear();
    }

    public static int count() {
        return SELECTED.size();
    }

    public static void reconcile(List<Perimeter> perimeters) {
        if (SELECTED.isEmpty() || perimeters == null) return;
        Set<String> valid = new HashSet<>();
        Map<String, BlockCluster> updated = new LinkedHashMap<>();
        for (Perimeter p : perimeters) {
            if (p.clusters == null) continue;
            for (BlockCluster c : p.clusters) {
                valid.add(c.key());
                if (SELECTED.containsKey(c.key())) {
                    updated.put(c.key(), c);
                }
            }
        }
        SELECTED.keySet().retainAll(valid);
        SELECTED.putAll(updated);
    }

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (SELECTED.isEmpty() || client.player == null || client.level == null) return;
            for (BlockCluster c : SELECTED.values()) {
                boolean isLava = "minecraft:lava".equals(c.blockId);
                int rgb = isLava ? 0xF56B24 : 0x9E47F5;
                int edge = isLava ? 0xFF9A54 : 0xCB76FF;
                AABB box = new AABB(c.minX, c.minY, c.minZ, c.maxX + 1, c.maxY + 1, c.maxZ + 1);
                Gizmos.cuboid(box.deflate(0.004), GizmoStyle.fill(0x33000000 | rgb)).setAlwaysOnTop();
                Gizmos.cuboid(box.inflate(0.004), GizmoStyle.stroke(0xF2000000 | edge, 2f)).setAlwaysOnTop();
            }
        });
    }
}
