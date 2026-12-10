package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

public record MotdTasksSavePayload(String json) implements CustomPacketPayload {
    public static final Type<MotdTasksSavePayload> ID = new Type<>(Carpet428.id("motd_tasks_save"));
    public static final StreamCodec<RegistryFriendlyByteBuf, MotdTasksSavePayload> CODEC = StreamCodec.ofMember(
        (p, b) -> b.writeUtf(p.json, 32_000),
        b -> new MotdTasksSavePayload(b.readUtf(32_000))
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
