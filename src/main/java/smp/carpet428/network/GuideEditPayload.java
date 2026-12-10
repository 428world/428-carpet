package smp.carpet428.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import smp.carpet428.Carpet428;

/** Cambio en las guías pedido por un OP. {@code folder} es la carpeta de la guía ("" = raíz). */
public record GuideEditPayload(String operation, String folder, String title, String value, String lang) implements CustomPayload {
    /** Trozo máximo de texto por paquete: el cliente no puede enviar más de 32 KB por paquete. */
    public static final int MAX_VALUE = 8_000;
    public static final Id<GuideEditPayload> ID = new Id<>(Carpet428.id("guide_edit"));
    public static final PacketCodec<RegistryByteBuf, GuideEditPayload> CODEC = PacketCodec.of((p, b) -> {
        b.writeString(p.operation, 24);
        b.writeString(p.folder, 64);
        b.writeString(p.title, 64);
        b.writeString(p.value, MAX_VALUE);
        b.writeString(p.lang, 8);
    }, b -> new GuideEditPayload(b.readString(24), b.readString(64), b.readString(64), b.readString(MAX_VALUE), b.readString(8)));

    @Override
    public Id<? extends CustomPayload> getId() { return ID; }
}
