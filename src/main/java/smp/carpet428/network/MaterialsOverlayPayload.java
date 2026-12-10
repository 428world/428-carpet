package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

public record MaterialsOverlayPayload(String json) implements CustomPacketPayload {
	public static final Type<MaterialsOverlayPayload> ID = new Type<>(Carpet428.id("materials_overlay"));
	public static final StreamCodec<RegistryFriendlyByteBuf, MaterialsOverlayPayload> CODEC = StreamCodec.ofMember(
		(p, b) -> b.writeUtf(p.json, 100_000),
		b -> new MaterialsOverlayPayload(b.readUtf(100_000)));
	@Override public Type<? extends CustomPacketPayload> type() { return ID; }
}
