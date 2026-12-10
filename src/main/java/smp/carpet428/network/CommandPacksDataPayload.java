package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

public record CommandPacksDataPayload(String json, boolean openScreen, boolean canEdit) implements CustomPacketPayload {
    public static final Type<CommandPacksDataPayload> ID = new Type<>(Carpet428.id("command_packs_data"));
    public static final StreamCodec<RegistryFriendlyByteBuf, CommandPacksDataPayload> CODEC = StreamCodec.ofMember(
        (p, b) -> { b.writeUtf(p.json, 1_000_000); b.writeBoolean(p.openScreen); b.writeBoolean(p.canEdit); },
        b -> new CommandPacksDataPayload(b.readUtf(1_000_000), b.readBoolean(), b.readBoolean()));
    @Override public Type<? extends CustomPacketPayload> type() { return ID; }
}
