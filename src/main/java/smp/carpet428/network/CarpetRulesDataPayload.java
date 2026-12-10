package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

public record CarpetRulesDataPayload(String json, boolean openScreen, String statusMessage, boolean statusError) implements CustomPacketPayload {
    public static final Type<CarpetRulesDataPayload> ID = new Type<>(Carpet428.id("carpet_rules_data"));
    public static final StreamCodec<RegistryFriendlyByteBuf, CarpetRulesDataPayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.stringUtf8(524_288), CarpetRulesDataPayload::json,
        ByteBufCodecs.BOOL, CarpetRulesDataPayload::openScreen,
        ByteBufCodecs.STRING_UTF8, CarpetRulesDataPayload::statusMessage,
        ByteBufCodecs.BOOL, CarpetRulesDataPayload::statusError,
        CarpetRulesDataPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
