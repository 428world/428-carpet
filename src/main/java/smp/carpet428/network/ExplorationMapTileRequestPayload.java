package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

public record ExplorationMapTileRequestPayload(String dimension, int regionX, int regionZ) implements CustomPacketPayload {
    public static final Type<ExplorationMapTileRequestPayload> ID = new Type<>(Carpet428.id("exploration_map_tile_request"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ExplorationMapTileRequestPayload> CODEC = StreamCodec.ofMember(
        (payload, buffer) -> { buffer.writeUtf(payload.dimension,96); buffer.writeInt(payload.regionX); buffer.writeInt(payload.regionZ); },
        buffer -> new ExplorationMapTileRequestPayload(buffer.readUtf(96),buffer.readInt(),buffer.readInt()));
    @Override public Type<? extends CustomPacketPayload> type() { return ID; }
}
