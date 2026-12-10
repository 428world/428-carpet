package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

public record ExplorationMapStatusPayload(float mspt) implements CustomPacketPayload {
    public static final Type<ExplorationMapStatusPayload> ID = new Type<>(Carpet428.id("exploration_map_status"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ExplorationMapStatusPayload> CODEC = StreamCodec.ofMember(
        (payload, buffer) -> buffer.writeFloat(payload.mspt),
        buffer -> new ExplorationMapStatusPayload(buffer.readFloat()));
    @Override public Type<? extends CustomPacketPayload> type() { return ID; }
}
