package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

/**
 * Regiones (.mca) de una dimensión con su marca (fecha y tamaño). {@code full}: lista completa al abrir el mapa;
 * si no, solo las que cambiaron mientras el mapa está abierto (marca 0 = la región ya no existe).
 */
public record ExplorationMapRegionsPayload(String dimension, boolean full, long[] regions, long[] stamps) implements CustomPacketPayload {
    /** Tope de regiones por mensaje (unas 65 000 ≈ 1 MB, muy por encima de un mundo normal). */
    public static final int MAX = 1 << 16;
    public static final Type<ExplorationMapRegionsPayload> ID = new Type<>(Carpet428.id("exploration_map_regions"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ExplorationMapRegionsPayload> CODEC = StreamCodec.ofMember(
        (payload, buffer) -> { buffer.writeUtf(payload.dimension, 96); buffer.writeBoolean(payload.full); buffer.writeVarInt(payload.regions.length); for (int i = 0; i < payload.regions.length; i++) { buffer.writeLong(payload.regions[i]); buffer.writeLong(payload.stamps[i]); } },
        buffer -> { String d = buffer.readUtf(96); boolean full = buffer.readBoolean(); int n = buffer.readVarInt(); if (n < 0 || n > MAX) throw new IllegalArgumentException("Demasiadas regiones: " + n); long[] r = new long[n], s = new long[n]; for (int i = 0; i < n; i++) { r[i] = buffer.readLong(); s[i] = buffer.readLong(); } return new ExplorationMapRegionsPayload(d, full, r, s); });
    @Override public Type<? extends CustomPacketPayload> type() { return ID; }
}
