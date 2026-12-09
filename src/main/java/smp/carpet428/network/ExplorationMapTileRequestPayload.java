package smp.carpet428.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import smp.carpet428.Carpet428;

public record ExplorationMapTileRequestPayload(String dimension, int regionX, int regionZ) implements CustomPayload {
    public static final Id<ExplorationMapTileRequestPayload> ID = new Id<>(Carpet428.id("exploration_map_tile_request"));
    public static final PacketCodec<RegistryByteBuf, ExplorationMapTileRequestPayload> CODEC = PacketCodec.of(
        (payload, buffer) -> { buffer.writeString(payload.dimension,96); buffer.writeInt(payload.regionX); buffer.writeInt(payload.regionZ); },
        buffer -> new ExplorationMapTileRequestPayload(buffer.readString(96),buffer.readInt(),buffer.readInt()));
    @Override public Id<? extends CustomPayload> getId() { return ID; }
}
