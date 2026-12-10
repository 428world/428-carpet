package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

public record CarpetRuleSetPayload(String managerId, String ruleName, String value, boolean saveDefault, boolean resetToDefault) implements CustomPacketPayload {
    public static final Type<CarpetRuleSetPayload> ID = new Type<>(Carpet428.id("carpet_rule_set"));
    public static final StreamCodec<RegistryFriendlyByteBuf, CarpetRuleSetPayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.STRING_UTF8, CarpetRuleSetPayload::managerId,
        ByteBufCodecs.STRING_UTF8, CarpetRuleSetPayload::ruleName,
        ByteBufCodecs.STRING_UTF8, CarpetRuleSetPayload::value,
        ByteBufCodecs.BOOL, CarpetRuleSetPayload::saveDefault,
        ByteBufCodecs.BOOL, CarpetRuleSetPayload::resetToDefault,
        CarpetRuleSetPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
