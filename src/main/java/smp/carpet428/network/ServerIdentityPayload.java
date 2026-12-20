package smp.carpet428.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;
import smp.carpet428.exploration.IdentidadServidor;

/** Identidad del servidor (ADR 0005). Va en la fase de configuración, antes de entrar al mundo y de que lleguen chunks. */
public record ServerIdentityPayload(String serverId, String mapId) implements CustomPacketPayload {
    public static final Type<ServerIdentityPayload> ID = new Type<>(Carpet428.id("server_identity"));
    public static final StreamCodec<FriendlyByteBuf, ServerIdentityPayload> CODEC = StreamCodec.ofMember(
        (p, b) -> { b.writeUtf(p.serverId, IdentidadServidor.MAX_ID); b.writeUtf(p.mapId, IdentidadServidor.MAX_ID); },
        b -> new ServerIdentityPayload(b.readUtf(IdentidadServidor.MAX_ID), b.readUtf(IdentidadServidor.MAX_ID))
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
