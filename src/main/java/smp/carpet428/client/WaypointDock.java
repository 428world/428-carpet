package smp.carpet428.client;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import smp.carpet428.network.ScreenOpenNetworking.DockState;
import smp.carpet428.network.ScreenOpenNetworking.WaypointInfo;

/**
 * Waypoints fijados en el dock (por jugador y servidor, en config/carpet428/dock_waypoints.json) e iconos de los waypoints.
 */
final class WaypointDock {
    private static final Gson GSON = new Gson();
    private static final Path CFG = FabricLoader.getInstance().getConfigDir().resolve("carpet428/dock_waypoints.json");
    private static Map<String, List<String>> pinned;

    private WaypointDock() {}

    private static String serverKey() {
        Minecraft client = Minecraft.getInstance();
        ServerData info = client.getCurrentServer();
        if (info != null && info.ip != null) return info.ip.toLowerCase(Locale.ROOT);
        return "local";
    }

    private static Map<String, List<String>> data() {
        if (pinned == null) {
            pinned = new LinkedHashMap<>();
            try {
                if (Files.exists(CFG)) {
                    Map<String, List<String>> read = GSON.fromJson(Files.readString(CFG), new TypeToken<Map<String, List<String>>>() {}.getType());
                    if (read != null) read.forEach((k, v) -> pinned.put(k, new ArrayList<>(v != null ? v : List.of())));
                }
            } catch (Exception ignored) { }
        }
        return pinned;
    }

    private static void save() {
        try {
            Files.createDirectories(CFG.getParent());
            Files.writeString(CFG, GSON.toJson(data()));
        } catch (Exception ignored) { }
    }

    private static List<String> names() {
        return data().computeIfAbsent(serverKey(), k -> new ArrayList<>());
    }

    static boolean isPinned(String name) {
        return names().stream().anyMatch(n -> n.equalsIgnoreCase(name));
    }

    static void toggle(String name) {
        List<String> list = names();
        if (!list.removeIf(n -> n.equalsIgnoreCase(name))) list.add(name);
        save();
    }

    /** Al renombrar un waypoint fijado, conserva su sitio en el dock. */
    static void rename(String old, String next) {
        List<String> list = names();
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).equalsIgnoreCase(old)) {
                list.set(i, next);
                save();
                return;
            }
        }
    }

    /** Waypoints fijados que siguen existiendo, en el orden en que se fijaron. */
    static List<WaypointInfo> resolve(DockState s) {
        if (s == null || !s.waypoints || s.waypointList == null || s.waypointList.isEmpty()) return List.of();
        List<WaypointInfo> out = new ArrayList<>();
        for (String name : names()) {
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
