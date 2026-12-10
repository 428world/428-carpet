package smp.carpet428.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import smp.carpet428.Carpet428;

/** Cliente → servidor: buscar un ítem en un lugar del Finder. mark = marcar los cofres con partículas. */
public record FinderQueryPayload(String place, String item, boolean mark) implements CustomPayload {
    public static final Id<FinderQueryPayload> ID = new Id<>(Carpet428.id("finder_query"));
    public static final PacketCodec<RegistryByteBuf, FinderQueryPayload> CODEC = PacketCodec.of(
        (p, b) -> {
            b.writeString(p.place == null ? "" : p.place, 64);
            b.writeString(p.item == null ? "" : p.item, 128);
            b.writeBoolean(p.mark);
        },
        b -> new FinderQueryPayload(b.readString(64), b.readString(128), b.readBoolean()));
    @Override public Id<? extends CustomPayload> getId() { return ID; }
}
