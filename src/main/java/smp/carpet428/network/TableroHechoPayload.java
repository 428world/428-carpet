package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

/** La respuesta a un {@link TableroCambioPayload}: {@code error} vacío si Trello lo aceptó. */
public record TableroHechoPayload(int req, String error) implements CustomPacketPayload {
    public static final Type<TableroHechoPayload> ID = new Type<>(Carpet428.id("tablero_hecho"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TableroHechoPayload> CODEC = StreamCodec.ofMember(
        (payload, buffer) -> {
            buffer.writeVarInt(payload.req);
            buffer.writeUtf(payload.error, 64);
        },
        buffer -> new TableroHechoPayload(buffer.readVarInt(), buffer.readUtf(64)));
    @Override public Type<? extends CustomPacketPayload> type() { return ID; }
}
