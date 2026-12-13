package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

public record StatsRegistryActionPayload(String action, String uuid, String value) implements CustomPacketPayload {
    public static final Type<StatsRegistryActionPayload> ID = new Type<>(Carpet428.id("stats_registry_action"));
    public static final StreamCodec<RegistryFriendlyByteBuf, StatsRegistryActionPayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.stringUtf8(32), StatsRegistryActionPayload::action,
        ByteBufCodecs.stringUtf8(64), StatsRegistryActionPayload::uuid,
        ByteBufCodecs.stringUtf8(4096), StatsRegistryActionPayload::value,
        StatsRegistryActionPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
