package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

public record CommandPacksUpdatePayload(String json) implements CustomPacketPayload {
    public static final Type<CommandPacksUpdatePayload> ID = new Type<>(Carpet428.id("update_command_packs"));
    public static final StreamCodec<RegistryFriendlyByteBuf, CommandPacksUpdatePayload> CODEC = StreamCodec.ofMember(
        (p, b) -> b.writeUtf(p.json, 1_000_000), b -> new CommandPacksUpdatePayload(b.readUtf(1_000_000)));
    @Override public Type<? extends CustomPacketPayload> type() { return ID; }
}
