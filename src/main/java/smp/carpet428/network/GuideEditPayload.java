package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

/** Cambio en las guías pedido por un OP. {@code folder} es la carpeta de la guía ("" = raíz). */
public record GuideEditPayload(String operation, String folder, String title, String value, String lang) implements CustomPacketPayload {
    /** Trozo máximo de texto por paquete: el cliente no puede enviar más de 32 KB por paquete. */
    public static final int MAX_VALUE = 8_000;
    public static final Type<GuideEditPayload> ID = new Type<>(Carpet428.id("guide_edit"));
    public static final StreamCodec<RegistryFriendlyByteBuf, GuideEditPayload> CODEC = StreamCodec.ofMember((p, b) -> {
        b.writeUtf(p.operation, 24);
        b.writeUtf(p.folder, 64);
        b.writeUtf(p.title, 64);
        b.writeUtf(p.value, MAX_VALUE);
        b.writeUtf(p.lang, 8);
    }, b -> new GuideEditPayload(b.readUtf(24), b.readUtf(64), b.readUtf(64), b.readUtf(MAX_VALUE), b.readUtf(8)));

    @Override
    public Type<? extends CustomPacketPayload> type() { return ID; }
}
