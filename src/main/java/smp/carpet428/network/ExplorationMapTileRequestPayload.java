package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

/** Pide una tesela del nivel {@code level}. knownVersion: versión que el cliente ya tiene (0 si nada); si coincide, el servidor no la reenvía. */
public record ExplorationMapTileRequestPayload(String dimension, int level, int x, int z, long knownVersion) implements CustomPacketPayload {
    public static final Type<ExplorationMapTileRequestPayload> ID = new Type<>(Carpet428.id("exploration_map_tile_request"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ExplorationMapTileRequestPayload> CODEC = StreamCodec.ofMember(
        (payload, buffer) -> { buffer.writeUtf(payload.dimension, 96); buffer.writeByte(payload.level); buffer.writeInt(payload.x); buffer.writeInt(payload.z); buffer.writeLong(payload.knownVersion); },
        buffer -> new ExplorationMapTileRequestPayload(buffer.readUtf(96), buffer.readByte(), buffer.readInt(), buffer.readInt(), buffer.readLong()));
    @Override public Type<? extends CustomPacketPayload> type() { return ID; }
}
