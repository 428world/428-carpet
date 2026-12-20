package smp.carpet428.client;

import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.world.level.storage.LevelResource;
import smp.carpet428.exploration.IdentidadServidor;
import smp.carpet428.network.ServerIdentityPayload;

/**
 * Le cuenta a {@link IdentidadServidor} lo que pasa con la conexión. Al cambiar de servidor en un proxy no hay
 * desconexión: el cliente vuelve a la fase de configuración y Fabric solo avisa con el INIT de esa fase.
 */
final class MapaActual {
    private static final IdentidadServidor IDENTIDAD = new IdentidadServidor(Minecraft.getInstance().gameDirectory.toPath().resolve("carpet428/map-cache"));
    /** Quién atiende ahora la conexión: el aviso de desconexión de una anterior puede llegar tarde y no cuenta. */
    private static Object listener;

    private MapaActual() { }

    /** La conexión en curso. Quien empieza algo se la guarda, para terminarlo en el mismo Mapa. */
    static IdentidadServidor.Conexion conexion() { return IDENTIDAD.conexion(); }

    static void register() {
        // En la primera entrada llega desde el hilo de red y no hay nada que recoger; en un cambio de servidor, desde el del juego.
        ClientConfigurationConnectionEvents.INIT.register((handler, client) -> {
            start(handler);
            if (client.isSameThread()) discard();
        });
        // Se atiende en el hilo de red, en orden: siempre antes de que acabe la configuración y, por tanto, antes del JOIN.
        ClientConfigurationNetworking.registerGlobalReceiver(ServerIdentityPayload.ID, (payload, context) ->
            IDENTIDAD.recibir(new IdentidadServidor.Ids(payload.serverId(), payload.mapId())));
        ClientConfigurationConnectionEvents.DISCONNECT.register((handler, client) -> end(handler));
        ClientPlayConnectionEvents.INIT.register((handler, client) -> handOver(handler));
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            discard(); // Aún no ha llegado ningún chunk.
            resolve(handler, client);
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            end(handler);
            client.execute(MapaActual::discard);
        });
    }

    private static synchronized void start(Object handler) { listener = handler; IDENTIDAD.olvidar(); }

    /** De la configuración al juego: es la misma conexión. */
    private static synchronized void handOver(Object handler) { listener = handler; }

    private static synchronized void end(Object handler) { if (listener == handler) { listener = null; IDENTIDAD.olvidar(); } }

    private static void resolve(ClientPacketListener handler, Minecraft client) {
        IdentidadServidor.Conexion conexion = IDENTIDAD.conexion();
        if (client.getSingleplayerServer() != null) {
            IDENTIDAD.resolverUnJugador(client.getSingleplayerServer().getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().toString());
        } else {
            ServerData server = handler.getServerData();
            IDENTIDAD.resolverServidor(server != null ? server.ip : null);
        }
        // En el mismo momento en que se sabe el Mapa: nadie ha podido leerlo ni escribirlo aún en esta conexión.
        MapTileCache.inherit(conexion);
    }

    /** Guarda lo pintado en el Mapa de la conexión en la que se pintó y olvida el resto de su estado. */
    private static void discard() {
        LocalMapChunks.reset();
        MapPrefetcher.reset();
        ExplorationMapScreen.forgetConnection();
    }
}
