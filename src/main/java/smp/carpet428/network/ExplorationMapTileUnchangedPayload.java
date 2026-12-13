package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

/** Respuesta a una petición de tesela cuando la que tiene el cliente sigue valiendo: no se reenvían los datos. */
public record ExplorationMapTileUnchangedPayload(String dimension, int level, int x, int z, long version) implements CustomPacketPayload {
    public static final Type<ExplorationMapTileUnchangedPayload> ID = new Type<>(Carpet428.id("exploration_map_tile_unchanged"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ExplorationMapTileUnchangedPayload> CODEC = StreamCodec.ofMember(
        (payload, buffer) -> { buffer.writeUtf(payload.dimension, 96); buffer.writeByte(payload.level); buffer.writeInt(payload.x); buffer.writeInt(payload.z); buffer.writeLong(payload.version); },
        buffer -> new ExplorationMapTileUnchangedPayload(buffer.readUtf(96), buffer.readByte(), buffer.readInt(), buffer.readInt(), buffer.readLong()));
    @Override public Type<? extends CustomPacketPayload> type() { return ID; }
}
