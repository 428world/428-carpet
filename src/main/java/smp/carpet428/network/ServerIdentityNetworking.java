package smp.carpet428.network;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationNetworking;
import smp.carpet428.config.Carpet428Config;
import smp.carpet428.exploration.IdentidadServidor;

/** Manda la Identidad del servidor a los clientes que la entienden, antes de que entren al mundo. */
public final class ServerIdentityNetworking {
    private ServerIdentityNetworking() {}

    public static void register() {
        PayloadTypeRegistry.clientboundConfiguration().register(ServerIdentityPayload.ID, ServerIdentityPayload.CODEC);
        ServerConfigurationConnectionEvents.CONFIGURE.register((handler, server) -> {
            if (!ServerConfigurationNetworking.canSend(handler, ServerIdentityPayload.ID)) return;
            IdentidadServidor.Ids ids = IdentidadServidor.ids(Carpet428Config.getServerIdentitySecret(), server.getWorldGenSettings().options().seed());
            if (ids != null) ServerConfigurationNetworking.send(handler, new ServerIdentityPayload(ids.servidor(), ids.mapa()));
        });
    }
}
