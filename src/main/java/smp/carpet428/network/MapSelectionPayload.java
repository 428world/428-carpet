package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

/**
 * Lo marcado en el mapa: crear un perímetro ("perimeter"), poner el almacén de un proyecto ("storage") o un waypoint
 * ("waypoint", o "waypoint_move" para mover uno que ya existe). target es el nombre; las coordenadas van en bloques.
 * En un waypoint cuentan x1, y1 y z1; y1 = {@link #SURFACE} lo deja sobre el suelo e y2 = 1 dice que en el Nether se
 * está viendo el techo de bedrock.
 */
public record MapSelectionPayload(String action, String target, String dimension, int x1, int y1, int z1, int x2, int y2, int z2) implements CustomPacketPayload {
    public static final int SURFACE = Integer.MIN_VALUE;
    public static final Type<MapSelectionPayload> ID = new Type<>(Carpet428.id("map_selection"));
    public static final StreamCodec<RegistryFriendlyByteBuf, MapSelectionPayload> CODEC = StreamCodec.ofMember((p, b) -> {
        b.writeUtf(p.action, 16);
        b.writeUtf(p.target, 80);
        b.writeUtf(p.dimension, 96);
        b.writeInt(p.x1); b.writeInt(p.y1); b.writeInt(p.z1);
        b.writeInt(p.x2); b.writeInt(p.y2); b.writeInt(p.z2);
    }, b -> new MapSelectionPayload(b.readUtf(16), b.readUtf(80), b.readUtf(96), b.readInt(), b.readInt(), b.readInt(), b.readInt(), b.readInt(), b.readInt()));

    @Override public Type<? extends CustomPacketPayload> type() { return ID; }
}
