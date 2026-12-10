package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

public record PerimeterDataPayload(String json, boolean openScreen, boolean canDelete) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<PerimeterDataPayload> ID = new CustomPacketPayload.Type<>(Carpet428.id("perimeter_data"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PerimeterDataPayload> CODEC = StreamCodec.ofMember(
        (payload, buf) -> {
            buf.writeUtf(payload.json, 1_000_000);
            buf.writeBoolean(payload.openScreen);
            buf.writeBoolean(payload.canDelete);
        },
        buf -> new PerimeterDataPayload(buf.readUtf(1_000_000), buf.readBoolean(), buf.readBoolean())
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
