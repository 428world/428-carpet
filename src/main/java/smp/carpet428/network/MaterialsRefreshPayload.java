package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

public record MaterialsRefreshPayload() implements CustomPacketPayload {
	public static final Type<MaterialsRefreshPayload> ID = new Type<>(Carpet428.id("materials_refresh"));
	public static final StreamCodec<RegistryFriendlyByteBuf, MaterialsRefreshPayload> CODEC = StreamCodec.ofMember(
		(p, b) -> {},
		b -> new MaterialsRefreshPayload());
	@Override public Type<? extends CustomPacketPayload> type() { return ID; }
}
