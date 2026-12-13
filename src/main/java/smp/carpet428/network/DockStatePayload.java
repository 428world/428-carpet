package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

public record DockStatePayload(String json) implements CustomPacketPayload {
    public static final Type<DockStatePayload> ID = new Type<>(Carpet428.id("dock_state"));
    public static final StreamCodec<RegistryFriendlyByteBuf, DockStatePayload> CODEC = StreamCodec.ofMember(
        (p, b) -> b.writeUtf(p.json, 128_000),
        b -> new DockStatePayload(b.readUtf(128_000))
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
