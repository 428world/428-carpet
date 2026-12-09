package smp.carpet428.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import smp.carpet428.Carpet428;

/** Servidor → cliente: resultado de una búsqueda del Finder en JSON (ver FinderNetworking.Result). */
public record FinderResultPayload(String json) implements CustomPayload {
    public static final Id<FinderResultPayload> ID = new Id<>(Carpet428.id("finder_result"));
    public static final PacketCodec<RegistryByteBuf, FinderResultPayload> CODEC = PacketCodec.of(
        (p, b) -> b.writeString(p.json == null ? "{}" : p.json, 262144),
        b -> new FinderResultPayload(b.readString(262144)));
    @Override public Id<? extends CustomPayload> getId() { return ID; }
}
