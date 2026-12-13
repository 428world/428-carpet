package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

/** El cliente pide las regiones de una dimensión con su marca; mientras el mapa siga abierto, el servidor le avisa de las que cambien. */
public record ExplorationMapRegionsRequestPayload(String dimension) implements CustomPacketPayload {
    public static final Type<ExplorationMapRegionsRequestPayload> ID = new Type<>(Carpet428.id("exploration_map_regions_request"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ExplorationMapRegionsRequestPayload> CODEC = StreamCodec.ofMember(
        (payload, buffer) -> buffer.writeUtf(payload.dimension, 96),
        buffer -> new ExplorationMapRegionsRequestPayload(buffer.readUtf(96)));
    @Override public Type<? extends CustomPacketPayload> type() { return ID; }
}
