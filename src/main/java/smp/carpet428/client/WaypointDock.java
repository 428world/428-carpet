package smp.carpet428.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import smp.carpet428.exploration.IdentidadServidor.Favoritos;
import smp.carpet428.network.ScreenOpenNetworking.DockState;
import smp.carpet428.network.ScreenOpenNetworking.WaypointInfo;

/**
 * Waypoints fijados en el dock (por servidor o, en un jugador, por mundo, en config/carpet428/dock_waypoints.json) e iconos de los waypoints.
 */
final class WaypointDock {
    private static final Favoritos PINNED = MapaActual.favoritos("dock_waypoints.json");

    private WaypointDock() {}

    static boolean isPinned(String name) {
        return PINNED.lista().stream().anyMatch(n -> n.equalsIgnoreCase(name));
    }

    static void toggle(String name) {
        PINNED.cambiar(list -> {
            if (!list.removeIf(n -> n.equalsIgnoreCase(name))) list.add(name);
        });
    }

    /** Al renombrar un waypoint fijado, conserva su sitio en el dock. */
    static void rename(String old, String next) {
        PINNED.cambiar(list -> {
            for (int i = 0; i < list.size(); i++) {
                if (list.get(i).equalsIgnoreCase(old)) {
                    list.set(i, next);
                    return;
                }
            }
        });
    }

    /** Waypoints fijados que siguen existiendo, en el orden en que se fijaron. */
    static List<WaypointInfo> resolve(DockState s) {
        if (s == null || !s.waypoints || s.waypointList == null || s.waypointList.isEmpty()) return List.of();
        List<WaypointInfo> out = new ArrayList<>();
        for (String name : PINNED.lista()) {
            for (WaypointInfo wp : s.waypointList) {
                if (wp.name.equalsIgnoreCase(name)) {
                    out.add(wp);
                    break;
                }
            }
        }
        return out;
    }

    static boolean hasIcon(WaypointInfo wp) {
        return wp.icon != null && !wp.icon.isEmpty() && !iconStack(wp.icon).isEmpty();
    }

    static ItemStack iconStack(String id) {
        Identifier ident = id == null ? null : Identifier.tryParse(id);
        if (ident == null || !BuiltInRegistries.ITEM.containsKey(ident)) return ItemStack.EMPTY;
        var item = BuiltInRegistries.ITEM.getValue(ident);
        return item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
    }

    /** Icono elegido o, si no hay, uno según la dimensión. */
    static ItemStack icon(WaypointInfo wp) {
        if (hasIcon(wp)) return iconStack(wp.icon);
        if ("minecraft:the_nether".equals(wp.dimension)) return new ItemStack(Items.NETHERRACK);
        if ("minecraft:the_end".equals(wp.dimension)) return new ItemStack(Items.END_STONE);
        return new ItemStack(Items.GRASS_BLOCK);
    }
}
