package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

public record CommandActionRunPayload(String packId) implements CustomPacketPayload {
    public static final Type<CommandActionRunPayload> ID = new Type<>(Carpet428.id("run_command_action"));
    public static final StreamCodec<RegistryFriendlyByteBuf, CommandActionRunPayload> CODEC = StreamCodec.ofMember(
        (p, b) -> b.writeUtf(p.packId, 36), b -> new CommandActionRunPayload(b.readUtf(36)));
    @Override public Type<? extends CustomPacketPayload> type() { return ID; }
}
