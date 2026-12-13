package smp.carpet428.network;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

/** Perímetros y almacenes de proyecto que el mapa dibuja encima de las teselas. */
public record MapOverlaysPayload(List<Overlay> overlays) implements CustomPacketPayload {
    public static final int PERIMETER = 0;
    public static final int STORAGE = 1;
    /** Tope por tipo: de sobra para un servidor y acota el paquete. */
    public static final int MAX_PER_KIND = 1024;

    /** Un rectángulo en bloques; {@code name} es el nombre del perímetro o el del proyecto. */
    public record Overlay(int kind, String name, String dimension, int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {}

    public static final Type<MapOverlaysPayload> ID = new Type<>(Carpet428.id("map_overlays"));
    public static final StreamCodec<RegistryFriendlyByteBuf, MapOverlaysPayload> CODEC = StreamCodec.ofMember((p, b) -> {
        b.writeVarInt(p.overlays.size());
        for (Overlay o : p.overlays) {
            b.writeByte(o.kind);
            b.writeUtf(o.name, 96);
            b.writeUtf(o.dimension, 96);
            b.writeInt(o.minX);
            b.writeInt(o.minY);
            b.writeInt(o.minZ);
            b.writeInt(o.maxX);
            b.writeInt(o.maxY);
            b.writeInt(o.maxZ);
        }
    }, b -> {
        int n = b.readVarInt();
        if (n < 0 || n > 2 * MAX_PER_KIND) throw new IllegalArgumentException("Demasiadas áreas en el mapa: " + n);
        List<Overlay> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            list.add(new Overlay(b.readByte(), b.readUtf(96), b.readUtf(96), b.readInt(), b.readInt(), b.readInt(), b.readInt(), b.readInt(), b.readInt()));
        }
        return new MapOverlaysPayload(list);
    });

    @Override public Type<? extends CustomPacketPayload> type() { return ID; }
}
