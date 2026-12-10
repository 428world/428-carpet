package smp.carpet428.bot;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

public record BotOpenData(int entityId, int selectedSlot, int gameModeCode, boolean canSetCreative, String statusLabel) {
    public static final StreamCodec<RegistryFriendlyByteBuf, BotOpenData> CODEC = StreamCodec.ofMember(
        (d, b) -> {
            b.writeVarInt(d.entityId);
            b.writeVarInt(d.selectedSlot);
            b.writeVarInt(d.gameModeCode);
            b.writeBoolean(d.canSetCreative);
            b.writeUtf(d.statusLabel);
        },
        b -> new BotOpenData(b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readBoolean(), b.readUtf())
    );
}
