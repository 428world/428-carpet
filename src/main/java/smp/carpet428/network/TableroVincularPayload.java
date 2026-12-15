package smp.carpet428.network;

import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

/**
 * Un OP vincula a un jugador con un miembro de Trello, o lo desvincula con {@code miembro} vacío. El
 * servidor contesta con un {@link TableroHechoPayload} del mismo {@code req}.
 */
public record TableroVincularPayload(int req, UUID jugador, String nombre, String miembro) implements CustomPacketPayload {
    public static final Type<TableroVincularPayload> ID = new Type<>(Carpet428.id("tablero_vincular"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TableroVincularPayload> CODEC = StreamCodec.ofMember(
        (payload, buffer) -> {
            buffer.writeVarInt(payload.req);
            buffer.writeUUID(payload.jugador);
            buffer.writeUtf(payload.nombre, 16);
            buffer.writeUtf(payload.miembro, 64);
        },
        buffer -> new TableroVincularPayload(buffer.readVarInt(), buffer.readUUID(), buffer.readUtf(16), buffer.readUtf(64)));
    @Override public Type<? extends CustomPacketPayload> type() { return ID; }
}
