package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

public record ScoreboardDetailPayload(String objectiveName, String json) implements CustomPacketPayload {
    public static final Type<ScoreboardDetailPayload> ID = new Type<>(Carpet428.id("scoreboard_detail"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ScoreboardDetailPayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.stringUtf8(128), ScoreboardDetailPayload::objectiveName,
        ByteBufCodecs.stringUtf8(524_288), ScoreboardDetailPayload::json,
        ScoreboardDetailPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
