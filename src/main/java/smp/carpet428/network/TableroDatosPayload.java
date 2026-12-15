package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

/**
 * El Tablero para un jugador: la respuesta de Trello comprimida con gzip, o el error.
 * {@code yo} es el miembro de Trello vinculado a este jugador ("" si no tiene Vínculo) y
 * {@code vinculos} todos los Vínculos en JSON, para la lista de "Jugadores".
 */
public record TableroDatosPayload(int req, String error, byte[] tablero, String yo, String vinculos) implements CustomPacketPayload {
    /** Lo más grande que cabe en un paquete al cliente, con margen. */
    public static final int MAX_BYTES = 1_000_000;
    public static final Type<TableroDatosPayload> ID = new Type<>(Carpet428.id("tablero_datos"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TableroDatosPayload> CODEC = StreamCodec.ofMember(
        (payload, buffer) -> {
            buffer.writeVarInt(payload.req);
            buffer.writeUtf(payload.error, 64);
            buffer.writeByteArray(payload.tablero);
            buffer.writeUtf(payload.yo, 64);
            buffer.writeUtf(payload.vinculos, 32_000);
        },
        buffer -> new TableroDatosPayload(buffer.readVarInt(), buffer.readUtf(64), buffer.readByteArray(MAX_BYTES),
            buffer.readUtf(64), buffer.readUtf(32_000)));
    @Override public Type<? extends CustomPacketPayload> type() { return ID; }

    // Un record compara los arrays por referencia: se comparan por contenido.
    @Override
    public boolean equals(Object o) {
        return o instanceof TableroDatosPayload p && req == p.req && error.equals(p.error)
            && java.util.Arrays.equals(tablero, p.tablero) && yo.equals(p.yo) && vinculos.equals(p.vinculos);
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(req, error, java.util.Arrays.hashCode(tablero), yo, vinculos);
    }

    @Override
    public String toString() {
        return "TableroDatosPayload[req=" + req + ", error=" + error + ", tablero=" + tablero.length + " bytes, yo=" + yo + "]";
    }
}
