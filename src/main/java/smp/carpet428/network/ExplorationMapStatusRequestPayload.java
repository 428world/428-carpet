package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

/** El mapa abierto pide el estado: mspt, jugadores de la dimensión que se ve y el bioma del bloque bajo el ratón. */
public record ExplorationMapStatusRequestPayload(String dimension, int x, int z) implements CustomPacketPayload {
    public static final Type<ExplorationMapStatusRequestPayload> ID = new Type<>(Carpet428.id("exploration_map_status_request"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ExplorationMapStatusRequestPayload> CODEC = StreamCodec.ofMember(
        (payload, buffer) -> { buffer.writeUtf(payload.dimension, 128); buffer.writeInt(payload.x); buffer.writeInt(payload.z); },
        buffer -> new ExplorationMapStatusRequestPayload(buffer.readUtf(128), buffer.readInt(), buffer.readInt()));
    @Override public Type<? extends CustomPacketPayload> type() { return ID; }
}
