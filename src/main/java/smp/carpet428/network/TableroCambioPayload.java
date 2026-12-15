package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

/** Un cambio del Tablero que pide el jugador, en JSON ({@link smp.carpet428.tablero.CambioJson}). */
public record TableroCambioPayload(int req, String cambio) implements CustomPacketPayload {
    /** Los paquetes al servidor no pasan de 32 KB: el texto va con margen para tildes y emojis. */
    public static final int MAX_CHARS = 30_000;
    public static final Type<TableroCambioPayload> ID = new Type<>(Carpet428.id("tablero_cambio"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TableroCambioPayload> CODEC = StreamCodec.ofMember(
        (payload, buffer) -> {
            buffer.writeVarInt(payload.req);
            buffer.writeUtf(payload.cambio, MAX_CHARS);
        },
        buffer -> new TableroCambioPayload(buffer.readVarInt(), buffer.readUtf(MAX_CHARS)));
    @Override public Type<? extends CustomPacketPayload> type() { return ID; }
}
