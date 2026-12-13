package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

public record ScreenOpenRequestPayload(String screen) implements CustomPacketPayload {
    public static final Type<ScreenOpenRequestPayload> ID = new Type<>(Carpet428.id("screen_open_request"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ScreenOpenRequestPayload> CODEC = StreamCodec.ofMember(
        (payload, buffer) -> buffer.writeUtf(payload.screen, 32),
        buffer -> new ScreenOpenRequestPayload(buffer.readUtf(32)));
    @Override public Type<? extends CustomPacketPayload> type() { return ID; }
}
