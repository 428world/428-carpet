package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

public record PerimeterHudPayload(String json) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<PerimeterHudPayload> ID = new CustomPacketPayload.Type<>(Carpet428.id("perimeter_hud"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PerimeterHudPayload> CODEC = StreamCodec.ofMember(
        (payload, buf) -> buf.writeUtf(payload.json, 262_144),
        buf -> new PerimeterHudPayload(buf.readUtf(262_144))
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
