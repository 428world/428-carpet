package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

public record ExplorationMapTilePayload(String dimension, int regionX, int regionZ, int[] colors) implements CustomPacketPayload {
    public static final Type<ExplorationMapTilePayload> ID = new Type<>(Carpet428.id("exploration_map_tile"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ExplorationMapTilePayload> CODEC = StreamCodec.ofMember(
        (payload, buffer) -> { buffer.writeUtf(payload.dimension,96); buffer.writeInt(payload.regionX); buffer.writeInt(payload.regionZ); buffer.writeVarIntArray(payload.colors); },
        buffer -> new ExplorationMapTilePayload(buffer.readUtf(96),buffer.readInt(),buffer.readInt(),buffer.readVarIntArray(16_384)));
    @Override public Type<? extends CustomPacketPayload> type() { return ID; }
}
