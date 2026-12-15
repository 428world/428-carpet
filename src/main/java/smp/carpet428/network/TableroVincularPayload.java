package smp.carpet428.network;

import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

/** Un OP vincula a un jugador con un miembro de Trello, o lo desvincula con {@code miembro} vacío. */
public record TableroVincularPayload(UUID jugador, String nombre, String miembro) implements CustomPacketPayload {
    public static final Type<TableroVincularPayload> ID = new Type<>(Carpet428.id("tablero_vincular"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TableroVincularPayload> CODEC = StreamCodec.ofMember(
        (payload, buffer) -> {
            buffer.writeUUID(payload.jugador);
            buffer.writeUtf(payload.nombre, 16);
            buffer.writeUtf(payload.miembro, 64);
        },
        buffer -> new TableroVincularPayload(buffer.readUUID(), buffer.readUtf(16), buffer.readUtf(64)));
    @Override public Type<? extends CustomPacketPayload> type() { return ID; }
}
