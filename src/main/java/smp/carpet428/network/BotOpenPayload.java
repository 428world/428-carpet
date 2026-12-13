package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;
import smp.carpet428.bot.BotOpenData;

public record BotOpenPayload(int syncId, BotOpenData data) implements CustomPacketPayload {
    public static final Type<BotOpenPayload> ID = new Type<>(Carpet428.id("bot_open"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BotOpenPayload> CODEC = StreamCodec.ofMember(
        (value, buf) -> {
            buf.writeVarInt(value.syncId);
            BotOpenData.CODEC.encode(buf, value.data);
        },
        buf -> new BotOpenPayload(buf.readVarInt(), BotOpenData.CODEC.decode(buf))
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
