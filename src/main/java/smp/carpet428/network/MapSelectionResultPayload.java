package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

/** Respuesta del servidor a {@link MapSelectionPayload}: si salió bien y el texto que ve el jugador. */
public record MapSelectionResultPayload(String action, String target, boolean ok, String message) implements CustomPacketPayload {
    public static final Type<MapSelectionResultPayload> ID = new Type<>(Carpet428.id("map_selection_result"));
    public static final StreamCodec<RegistryFriendlyByteBuf, MapSelectionResultPayload> CODEC = StreamCodec.ofMember((p, b) -> {
        b.writeUtf(p.action, 16);
        b.writeUtf(p.target, 80);
        b.writeBoolean(p.ok);
        b.writeUtf(p.message, 256);
    }, b -> new MapSelectionResultPayload(b.readUtf(16), b.readUtf(80), b.readBoolean(), b.readUtf(256)));

    @Override public Type<? extends CustomPacketPayload> type() { return ID; }
}
