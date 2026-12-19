package smp.carpet428.network;

import java.util.Locale;
import java.util.regex.Pattern;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import smp.carpet428.Settings428;
import smp.carpet428.materials.MaterialsStore;
import smp.carpet428.perimeters.Perimeter;
import smp.carpet428.perimeters.PerimeterStore;
import smp.carpet428.waypoint.WaypointStore;
import smp.carpet428.waypoint.WaypointSurface;

/**
 * Áreas elegidas en el mapa: perímetros nuevos y almacenes de proyecto. Comprueba lo mismo que
 * /perimeter y /projects storage add, para que la interfaz no dé más permisos que los comandos.
 */
public final class MapSelectionNetworking {
    private static final Pattern PERIMETER_ID = Pattern.compile("[a-z0-9_-]{1,48}");
    private static final long MAX_PERIMETER_VOLUME = 200_000_000L;
    /** Lado máximo de un almacén: de sobra para cualquier sala de cofres y sin recorrer medio mundo. */
    private static final int MAX_STORAGE_SIDE = 1024;

    private MapSelectionNetworking() {}

    public static void registerPayloads() {
        PayloadTypeRegistry.serverboundPlay().register(MapSelectionPayload.ID, MapSelectionPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(MapSelectionResultPayload.ID, MapSelectionResultPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(MapOverlaysPayload.ID, MapOverlaysPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(MapSelectionPayload.ID, (payload, context) -> context.server().execute(() -> {
            ServerPlayer player = context.player();
            if (payload.action().startsWith("waypoint")) {
                createWaypoint(context.server(), player, payload);
                return;
            }
            String error = switch (payload.action()) {
                case "perimeter" -> createPerimeter(context.server(), player, payload);
                case "storage" -> assignStorage(context.server(), player, payload);
                default -> "Acción desconocida.";
            };
            String message = error != null ? error : switch (payload.action()) {
                case "perimeter" -> "Perímetro creado: " + payload.target().toLowerCase(Locale.ROOT);
                default -> "Almacén asignado a " + payload.target();
            };
            reply(player, payload, error == null, message);
            if (error == null) sendOverlays(player);
        }));
    }

    /**
     * Manda al jugador lo que el mapa dibuja encima: los perímetros (los ve quien ve la pestaña Perímetros)
     * y los almacenes de proyecto (solo OP, igual que su gestión).
     */
    public static void sendOverlays(ServerPlayer player) {
        if (!ServerPlayNetworking.canSend(player, MapOverlaysPayload.ID)) return;
        java.util.List<MapOverlaysPayload.Overlay> out = new java.util.ArrayList<>();
        if (Settings428.commandPerimeters) {
            int n = 0;
            for (Perimeter p : PerimeterStore.all()) {
                if (n++ >= MapOverlaysPayload.MAX_PER_KIND) break;
                String name = p.name != null && !p.name.isBlank() ? p.name : p.id;
                out.add(new MapOverlaysPayload.Overlay(MapOverlaysPayload.PERIMETER, clip(name), clip(p.dimension),
                    p.minX, p.minY, p.minZ, p.maxX, p.maxY, p.maxZ));
            }
        }
        if (Settings428.commandProjects && isOp(player)) {
            int n = 0;
            outer:
            for (var list : MaterialsStore.all()) {
                for (MaterialsStore.StorageRegion r : MaterialsStore.getRegions(list.name)) {
                    if (n++ >= MapOverlaysPayload.MAX_PER_KIND) break outer;
                    out.add(new MapOverlaysPayload.Overlay(MapOverlaysPayload.STORAGE, clip(list.name), clip(r.dimension),
                        Math.min(r.x1, r.x2), Math.min(r.y1, r.y2), Math.min(r.z1, r.z2),
                        Math.max(r.x1, r.x2), Math.max(r.y1, r.y2), Math.max(r.z1, r.z2)));
                }
            }
        }
        ServerPlayNetworking.send(player, new MapOverlaysPayload(out));
    }

    private static String clip(String s) {
        if (s == null) return "";
        return s.length() > 96 ? s.substring(0, 96) : s;
    }

    private static boolean isOp(ServerPlayer player) {
        return player.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER);
    }

    private static ServerLevel level(MinecraftServer server, String dimension) {
        Identifier id = Identifier.tryParse(dimension);
        return id == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, id));
    }

    /** Las dos esquinas con la Y recortada a la altura del mundo. */
    private static BlockPos[] corners(ServerLevel world, MapSelectionPayload p) {
        int minY = world.getMinY();
        int maxY = world.getMaxY();
        int y1 = Math.max(minY, Math.min(maxY, Math.min(p.y1(), p.y2())));
        int y2 = Math.max(minY, Math.min(maxY, Math.max(p.y1(), p.y2())));
        return new BlockPos[] {
            new BlockPos(Math.min(p.x1(), p.x2()), y1, Math.min(p.z1(), p.z2())),
            new BlockPos(Math.max(p.x1(), p.x2()), y2, Math.max(p.z1(), p.z2()))
        };
    }

    private static void reply(ServerPlayer player, MapSelectionPayload p, boolean ok, String message) {
        if (ServerPlayNetworking.canSend(player, MapSelectionResultPayload.ID))
            ServerPlayNetworking.send(player, new MapSelectionResultPayload(p.action(), p.target(), ok, message));
    }

    private static String waypointError(ServerLevel world, MapSelectionPayload p) {
        if (!Settings428.commandWaypoints) return "Los waypoints están desactivados en este servidor.";
        if (!WaypointStore.isValidName(p.target())) return "Nombre: letras, números, _ o - (máx. 32, sin espacios).";
        if (world == null) return "No existe la dimensión " + p.dimension() + ".";
        if (Math.abs((long) p.x1()) >= Level.MAX_LEVEL_SIZE || Math.abs((long) p.z1()) >= Level.MAX_LEVEL_SIZE) return "Ese punto está fuera del mundo.";
        if (!p.action().equals("waypoint_move") && WaypointStore.get(p.target()) != null) return "Ya existe un waypoint llamado " + p.target() + ".";
        return null;
    }

    /**
     * Pone un waypoint como /waypoints add, para cualquier jugador. Sin altura, lo deja sobre el suelo: el chunk se lee
     * del disco sin esperarlo en el hilo del servidor y sin generar terreno nuevo.
     */
    private static void createWaypoint(MinecraftServer server, ServerPlayer player, MapSelectionPayload p) {
        ServerLevel world = level(server, p.dimension());
        String error = waypointError(world, p);
        if (error != null) {
            reply(player, p, false, error);
            return;
        }
        if (p.y1() != MapSelectionPayload.SURFACE) {
            saveWaypoint(server, player, world, p, Math.clamp(p.y1(), world.getMinY(), world.getMaxY()));
            return;
        }
        world.getChunkSource().getChunkFuture(p.x1() >> 4, p.z1() >> 4, ChunkStatus.EMPTY, true).whenCompleteAsync((result, failure) -> {
            ChunkAccess chunk = failure == null && result != null ? result.orElse(null) : null;
            Integer y = chunk == null ? null : WaypointSurface.standY(chunk, p.x1(), p.z1(), world.dimension() == Level.NETHER && p.y2() != 1);
            if (y == null) reply(player, p, false, "Ahí no hay suelo: pon la altura Y.");
            else saveWaypoint(server, player, world, p, y);
        }, server);
    }

    private static void saveWaypoint(MinecraftServer server, ServerPlayer player, ServerLevel world, MapSelectionPayload p, int y) {
        // Se vuelve a mirar: mientras se leía el chunk otro jugador ha podido usar el nombre.
        String error = waypointError(world, p);
        if (error != null) {
            reply(player, p, false, error);
            return;
        }
        boolean existed = WaypointStore.get(p.target()) != null;
        WaypointStore.Waypoint wp = new WaypointStore.Waypoint();
        wp.name = p.target();
        wp.dimension = world.dimension().identifier().toString();
        wp.x = p.x1() + 0.5;
        wp.y = y;
        wp.z = p.z1() + 0.5;
        wp.createdBy = player.getName().getString();
        WaypointStore.putKeepingLook(wp);
        reply(player, p, true, (existed ? "Waypoint movido: " : "Waypoint creado: ") + wp.name + " (" + p.x1() + ", " + y + ", " + p.z1() + ")");
        ScreenOpenNetworking.broadcastDockState(server);
    }

    private static String createPerimeter(MinecraftServer server, ServerPlayer player, MapSelectionPayload p) {
        if (!Settings428.commandPerimeters) return "Perímetros está desactivado en este servidor.";
        String rawName = p.target().trim();
        String id = rawName.toLowerCase(Locale.ROOT);
        if (!PERIMETER_ID.matcher(id).matches()) return "El nombre debe usar minúsculas, números, _ o - (máx. 48 caracteres).";
        if (PerimeterStore.get(id) != null) return "Ya hay un perímetro llamado " + id + ": cambia sus límites desde Perímetros.";
        ServerLevel world = level(server, p.dimension());
        if (world == null) return "No existe la dimensión " + p.dimension() + ".";
        BlockPos[] c = corners(world, p);
        long volume = ((long) c[1].getX() - c[0].getX() + 1) * ((long) c[1].getY() - c[0].getY() + 1) * ((long) c[1].getZ() - c[0].getZ() + 1);
        if (volume > MAX_PERIMETER_VOLUME) return "El área supera el límite de 200.000.000 bloques: baja la altura o el tamaño.";
        String tooWide = Perimeter.chunkLimitError(c[0].getX(), c[0].getZ(), c[1].getX(), c[1].getZ());
        if (tooWide != null) return tooWide;
        ResourceKey<Level> dim = world.dimension();
        Perimeter perimeter = new Perimeter(id, rawName, dim, c[0], c[1]);
        perimeter.requestedBy = player.getStringUUID();
        PerimeterStore.put(perimeter);
        PerimeterNetworking.broadcastAll(server);
        return null;
    }

    private static String assignStorage(MinecraftServer server, ServerPlayer player, MapSelectionPayload p) {
        if (!Settings428.commandProjects) return "Proyectos está desactivado en este servidor.";
        if (!isOp(player)) return "Solo un OP puede asignar almacenes.";
        String name = p.target();
        if (MaterialsStore.get(name) == null) return "No existe el proyecto " + name + ".";
        ServerLevel world = level(server, p.dimension());
        if (world == null) return "No existe la dimensión " + p.dimension() + ".";
        BlockPos[] c = corners(world, p);
        if (c[1].getX() - c[0].getX() >= MAX_STORAGE_SIDE || c[1].getZ() - c[0].getZ() >= MAX_STORAGE_SIDE)
            return "El almacén no puede medir más de " + MAX_STORAGE_SIDE + " bloques de lado.";
        MaterialsStore.replaceStorageRegion(name, world.dimension().identifier().toString(), c[0], c[1]);
        ScreenOpenNetworking.sendDockState(player);
        return null;
    }
}
