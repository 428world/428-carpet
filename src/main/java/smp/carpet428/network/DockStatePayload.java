package smp.carpet428.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import smp.carpet428.Carpet428;

public record DockStatePayload(String json) implements CustomPayload {
    public static final Id<DockStatePayload> ID = new Id<>(Carpet428.id("dock_state"));
    public static final PacketCodec<RegistryByteBuf, DockStatePayload> CODEC = PacketCodec.of(
        (p, b) -> b.writeString(p.json, 128_000),
        b -> new DockStatePayload(b.readString(128_000))
    );

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
