package smp.carpet428.network;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks the protocol version advertised by connected Carpet428 clients
 * so legacy clients (e.g. 2.0.0) receive friendly chat notices instead of decoder crashes.
 */
public final class ProtocolHandshake {
    public static final String UPDATE_LOCATION = "Discord: Resources/Carpet428";
    private static final Map<UUID, Integer> CLIENT_PROTOCOLS = new ConcurrentHashMap<>();

    private ProtocolHandshake() {}

    public static void registerPayloads() {
        PayloadTypeRegistry.serverboundPlay().register(ClientHelloPayload.ID, ClientHelloPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(ClientHelloPayload.ID, (payload, context) ->
            context.server().execute(() ->
                CLIENT_PROTOCOLS.put(context.player().getUUID(), payload.protocolVersion())
            )
        );
    }

    public static boolean hasVersion(ServerPlayer player, int minVersion) {
        if (player == null) return false;
        return CLIENT_PROTOCOLS.getOrDefault(player.getUUID(), 1) >= minVersion;
    }

    public static void onPlayerDisconnect(ServerPlayer player) {
        if (player != null) {
            CLIENT_PROTOCOLS.remove(player.getUUID());
        }
    }

    public static void onServerStopping() {
        CLIENT_PROTOCOLS.clear();
    }
}
