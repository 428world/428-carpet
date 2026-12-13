package smp.carpet428.network;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

/** Cofres que el cliente tiene que resaltar (cajas y ruta de partículas) durante {@code ticks}. */
public record FinderMarksPayload(List<BlockPos> positions, int ticks) implements CustomPacketPayload {
    public static final int MAX = 256;
    public static final Type<FinderMarksPayload> ID = new Type<>(Carpet428.id("finder_marks"));
    public static final StreamCodec<RegistryFriendlyByteBuf, FinderMarksPayload> CODEC = StreamCodec.ofMember(
        (p, b) -> {
            int n = Math.min(MAX, p.positions.size());
            b.writeVarInt(n);
            for (int i = 0; i < n; i++) b.writeBlockPos(p.positions.get(i));
            b.writeVarInt(p.ticks);
        },
        b -> {
            int n = Math.min(MAX, b.readVarInt());
            List<BlockPos> list = new ArrayList<>(n);
            for (int i = 0; i < n; i++) list.add(b.readBlockPos());
            return new FinderMarksPayload(list, b.readVarInt());
        }
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
