package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

public record ClientHelloPayload(int protocolVersion) implements CustomPacketPayload {
    public static final int CURRENT_PROTOCOL_VERSION = 2;
    public static final Type<ClientHelloPayload> ID = new Type<>(Carpet428.id("client_hello"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ClientHelloPayload> CODEC = StreamCodec.ofMember(
        (p, b) -> b.writeVarInt(p.protocolVersion),
        b -> new ClientHelloPayload(b.readVarInt())
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
