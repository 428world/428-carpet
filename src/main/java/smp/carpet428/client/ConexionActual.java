package smp.carpet428.client;

import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.level.storage.LevelResource;
import smp.carpet428.exploration.Favoritos;
import smp.carpet428.exploration.IdentidadServidor;
import smp.carpet428.network.ServerIdentityPayload;

/**
 * La conexión en curso: le cuenta a {@link IdentidadServidor} cuándo empieza, cuándo se sabe su Mapa y cuándo acaba.
 * Al cambiar de servidor en un proxy no hay desconexión: el cliente vuelve a la fase de configuración y Fabric solo
 * avisa con el INIT de esa fase.
 */
public final class ConexionActual {
    private static final IdentidadServidor IDENTIDAD = new IdentidadServidor(Minecraft.getInstance().gameDirectory.toPath().resolve("carpet428/map-cache"));
    /** Quién atiende ahora la conexión: el aviso de desconexión de una anterior puede llegar tarde y no cuenta. */
    private static volatile Object listener;

    private ConexionActual() { }

    /** La conexión en curso. Quien empieza algo se la guarda, para terminarlo en el mismo Mapa. */
    static IdentidadServidor.Conexion conexion() { return IDENTIDAD.conexion(); }

    /** Los favoritos que se guardan en ese archivo de config/carpet428. */
    static Favoritos favoritos(String archivo) {
        return IDENTIDAD.favoritos(FabricLoader.getInstance().getConfigDir().resolve("carpet428").resolve(archivo));
    }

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
            join(handler, client);
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            end(handler);
            client.execute(ConexionActual::discard);
        });
    }

    private static synchronized void start(Object handler) { listener = handler; IDENTIDAD.olvidar(); }

    /** De la configuración al juego: es la misma conexión. */
    private static synchronized void handOver(Object handler) { listener = handler; }

    private static synchronized void end(Object handler) { if (listener == handler) { listener = null; IDENTIDAD.olvidar(); } }

    /**
     * En un jugador, al entrar ya se sabe el Mapa. En un servidor solo los favoritos: el Mapa espera al spawn
     * ({@link #onSpawn}), que llega después.
     */
    private static void join(ClientPacketListener handler, Minecraft client) {
        IntegratedServer anfitrion = client.getSingleplayerServer();
        if (anfitrion != null) {
            String mundo = anfitrion.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().toString();
            IDENTIDAD.fijarFavoritosDeUnJugador(mundo);
            // La semilla no cambia con el servidor en marcha, así que se puede leer desde el hilo del juego.
            long semilla = anfitrion.getWorldGenSettings().options().seed();
            fijarMapa(IDENTIDAD.conexion(), () -> IDENTIDAD.resolverUnJugador(mundo, semilla));
        } else IDENTIDAD.fijarFavoritosDeServidor(direccion(handler));
    }

    /**
     * Llega el spawn del mundo, en el hilo del juego. Se manda al entrar, antes de los chunks, y otra vez al cambiar de
     * dimensión o moverlo: solo cuenta el primero. No se lee del nivel porque hasta que llega tiene uno inventado.
     */
    public static void onSpawn(ClientPacketListener handler, LevelData.RespawnData spawn) {
        IdentidadServidor.Conexion conexion = IDENTIDAD.conexion();
        if (listener != handler || conexion.mapa() != null || Minecraft.getInstance().getSingleplayerServer() != null) return;
        BlockPos pos = spawn.pos();
        fijarMapa(conexion, () -> IDENTIDAD.resolverServidor(direccion(handler),
            new IdentidadServidor.Spawn(spawn.dimension().identifier().toString(), pos.getX(), pos.getY(), pos.getZ())));
    }

    /** Hereda en el mismo momento en que se sabe el Mapa: nadie ha podido leerlo ni escribirlo aún en esta conexión. */
    private static void fijarMapa(IdentidadServidor.Conexion conexion, Runnable resolver) {
        resolver.run();
        MapTileCache.inherit(conexion);
    }

    private static String direccion(ClientPacketListener handler) {
        ServerData server = handler.getServerData();
        return server != null ? server.ip : null;
    }

    /** Guarda lo pintado en el Mapa de la conexión en la que se pintó y olvida el resto de su estado. */
    private static void discard() {
        LocalMapChunks.reset();
        MapPrefetcher.reset();
        ExplorationMapScreen.forgetConnection();
    }
}
