package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

/** Cliente → servidor: buscar un ítem en un lugar del Finder. mark = marcar los cofres con partículas. */
public record FinderQueryPayload(String place, String item, boolean mark) implements CustomPacketPayload {
    public static final Type<FinderQueryPayload> ID = new Type<>(Carpet428.id("finder_query"));
    public static final StreamCodec<RegistryFriendlyByteBuf, FinderQueryPayload> CODEC = StreamCodec.ofMember(
        (p, b) -> {
            b.writeUtf(p.place == null ? "" : p.place, 64);
            b.writeUtf(p.item == null ? "" : p.item, 128);
            b.writeBoolean(p.mark);
        },
        b -> new FinderQueryPayload(b.readUtf(64), b.readUtf(128), b.readBoolean()));
    @Override public Type<? extends CustomPacketPayload> type() { return ID; }
}
