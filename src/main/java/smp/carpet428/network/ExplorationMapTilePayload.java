package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

/** Una tesela del mapa: colores sin relieve, alturas y agua, comprimidos (ver {@code MapTiles.encode}). */
public record ExplorationMapTilePayload(String dimension, int level, int x, int z, long version, byte[] data) implements CustomPacketPayload {
    public static final int MAX_BYTES = 1 << 18;
    public static final Type<ExplorationMapTilePayload> ID = new Type<>(Carpet428.id("exploration_map_tile"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ExplorationMapTilePayload> CODEC = StreamCodec.ofMember(
        (payload, buffer) -> { buffer.writeUtf(payload.dimension, 96); buffer.writeByte(payload.level); buffer.writeInt(payload.x); buffer.writeInt(payload.z); buffer.writeLong(payload.version); buffer.writeByteArray(payload.data); },
        buffer -> new ExplorationMapTilePayload(buffer.readUtf(96), buffer.readByte(), buffer.readInt(), buffer.readInt(), buffer.readLong(), buffer.readByteArray(MAX_BYTES)));
    @Override public Type<? extends CustomPacketPayload> type() { return ID; }
}
