package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

/** El cliente pide el Tablero al servidor (ADR 0003). */
public record TableroPedirPayload(int req) implements CustomPacketPayload {
    public static final Type<TableroPedirPayload> ID = new Type<>(Carpet428.id("tablero_pedir"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TableroPedirPayload> CODEC = StreamCodec.ofMember(
        (payload, buffer) -> buffer.writeVarInt(payload.req),
        buffer -> new TableroPedirPayload(buffer.readVarInt()));
    @Override public Type<? extends CustomPacketPayload> type() { return ID; }
}
