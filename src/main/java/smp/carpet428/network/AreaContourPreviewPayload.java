package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

public record AreaContourPreviewPayload(
    boolean ok,
    String message,
    String dimension,
    int columnCount,
    int previewSize,
    String previewGrid,
    String blockId
) implements CustomPacketPayload {
    public static final Type<AreaContourPreviewPayload> ID = new Type<>(Carpet428.id("area_contour_preview"));
    public static final StreamCodec<RegistryFriendlyByteBuf, AreaContourPreviewPayload> CODEC = StreamCodec.ofMember(
        (p, b) -> {
            b.writeBoolean(p.ok);
            b.writeUtf(p.message != null ? p.message : "", 512);
            b.writeUtf(p.dimension != null ? p.dimension : "", 128);
            b.writeVarInt(p.columnCount);
            b.writeVarInt(p.previewSize);
            b.writeUtf(p.previewGrid != null ? p.previewGrid : "", 4096);
            b.writeUtf(p.blockId != null ? p.blockId : "", 128);
        },
        b -> new AreaContourPreviewPayload(
            b.readBoolean(),
            b.readUtf(512),
            b.readUtf(128),
            b.readVarInt(),
            b.readVarInt(),
            b.readUtf(4096),
            b.readUtf(128)
        )
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
