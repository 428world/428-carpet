package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

/**
 * El cliente, que lee el Tablero de Trello con su sesión (ADR 0004), pide los Vínculos y de paso dice qué
 * miembro de Trello es ({@code miembro}, "" si no lo sabe) para quedar vinculado. Se contesta con un
 * {@link TableroDatosPayload} sin Tablero.
 */
public record TableroVinculosPedirPayload(int req, String miembro) implements CustomPacketPayload {
    public static final Type<TableroVinculosPedirPayload> ID = new Type<>(Carpet428.id("tablero_vinculos"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TableroVinculosPedirPayload> CODEC = StreamCodec.ofMember(
        (payload, buffer) -> {
            buffer.writeVarInt(payload.req);
            buffer.writeUtf(payload.miembro, 64);
        },
        buffer -> new TableroVinculosPedirPayload(buffer.readVarInt(), buffer.readUtf(64)));
    @Override public Type<? extends CustomPacketPayload> type() { return ID; }
}
