package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

public record PerimeterActionPayload(String action, String perimeterId, String arg1, String arg2) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<PerimeterActionPayload> ID = new CustomPacketPayload.Type<>(Carpet428.id("perimeter_action"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PerimeterActionPayload> CODEC = StreamCodec.ofMember(
        (payload, buf) -> {
            buf.writeUtf(payload.action, 64);
            buf.writeUtf(payload.perimeterId, 64);
            buf.writeUtf(payload.arg1, 256);
            buf.writeUtf(payload.arg2, 256);
        },
        buf -> new PerimeterActionPayload(
            buf.readUtf(64),
            buf.readUtf(64),
            buf.readUtf(256),
            buf.readUtf(256)
        )
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
