package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

/** Servidor → cliente: resultado de una búsqueda del Finder en JSON (ver FinderNetworking.Result). */
public record FinderResultPayload(String json) implements CustomPacketPayload {
    public static final Type<FinderResultPayload> ID = new Type<>(Carpet428.id("finder_result"));
    public static final StreamCodec<RegistryFriendlyByteBuf, FinderResultPayload> CODEC = StreamCodec.ofMember(
        (p, b) -> b.writeUtf(p.json == null ? "{}" : p.json, 262144),
        b -> new FinderResultPayload(b.readUtf(262144)));
    @Override public Type<? extends CustomPacketPayload> type() { return ID; }
}
