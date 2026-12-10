package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

public record ExplorationMapStatusRequestPayload() implements CustomPacketPayload {
    public static final Type<ExplorationMapStatusRequestPayload> ID = new Type<>(Carpet428.id("exploration_map_status_request"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ExplorationMapStatusRequestPayload> CODEC = StreamCodec.ofMember(
        (payload, buffer) -> {},
        buffer -> new ExplorationMapStatusRequestPayload());
    @Override public Type<? extends CustomPacketPayload> type() { return ID; }
}
