package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

public record TodoActionPayload(String action, int index, String text) implements CustomPacketPayload {
    public static final Type<TodoActionPayload> ID = new Type<>(Carpet428.id("todo_action"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TodoActionPayload> CODEC = StreamCodec.ofMember(
        (p, b) -> {
            b.writeUtf(p.action, 16);
            b.writeVarInt(p.index);
            b.writeUtf(p.text, 256);
        },
        b -> new TodoActionPayload(b.readUtf(16), b.readVarInt(), b.readUtf(256))
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
