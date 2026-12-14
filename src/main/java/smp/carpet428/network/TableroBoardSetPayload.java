package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

/** "Cambiar tablero": la URL (o el id) que pega un OP. El servidor guarda solo el id. */
public record TableroBoardSetPayload(String url) implements CustomPacketPayload {
    public static final Type<TableroBoardSetPayload> ID = new Type<>(Carpet428.id("tablero_board_set"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TableroBoardSetPayload> CODEC = StreamCodec.ofMember(
        (payload, buffer) -> buffer.writeUtf(payload.url, 512),
        buffer -> new TableroBoardSetPayload(buffer.readUtf(512)));
    @Override public Type<? extends CustomPacketPayload> type() { return ID; }
}
