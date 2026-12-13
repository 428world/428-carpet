package smp.carpet428.network;

import java.util.ArrayList;
import java.util.List;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

/** Borra el resumen del mapa en el servidor: de las regiones de {@code tiles} (visibleOnly) o de toda la dimensión. */
public record ExplorationMapClearCachePayload(String dimension, boolean visibleOnly, List<TileCoord> tiles) implements CustomPacketPayload {
	/** Regiones como máximo en un paquete: se comprueba antes de reservar la lista, que el número lo manda el cliente. */
	public static final int MAX_TILES = 16_384;
	public static final Type<ExplorationMapClearCachePayload> ID = new Type<>(Carpet428.id("exploration_map_clear_cache"));
	public static final StreamCodec<RegistryFriendlyByteBuf, ExplorationMapClearCachePayload> CODEC = StreamCodec.ofMember(
		(payload, buffer) -> { buffer.writeUtf(payload.dimension, 96); buffer.writeBoolean(payload.visibleOnly); buffer.writeVarInt(payload.tiles.size()); for (TileCoord t : payload.tiles) { buffer.writeInt(t.x); buffer.writeInt(t.z); } },
		buffer -> { String d = buffer.readUtf(96); boolean v = buffer.readBoolean(); int c = buffer.readVarInt(); if (c < 0 || c > MAX_TILES || c > buffer.readableBytes() / 8) throw new DecoderException("Demasiadas regiones en el paquete: " + c); List<TileCoord> tiles = new ArrayList<>(c); for (int i = 0; i < c; i++) tiles.add(new TileCoord(buffer.readInt(), buffer.readInt())); return new ExplorationMapClearCachePayload(d, v, List.copyOf(tiles)); });
	@Override public Type<? extends CustomPacketPayload> type() { return ID; }
	public record TileCoord(int x, int z) {}
}
