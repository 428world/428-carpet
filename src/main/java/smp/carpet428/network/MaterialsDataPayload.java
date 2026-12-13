package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

public record MaterialsDataPayload(String json, boolean open) implements CustomPacketPayload {
	public static final Type<MaterialsDataPayload> ID = new Type<>(Carpet428.id("materials_data"));
	public static final StreamCodec<RegistryFriendlyByteBuf, MaterialsDataPayload> CODEC = StreamCodec.ofMember(
		(p, b) -> { b.writeUtf(p.json, 900_000); b.writeBoolean(p.open); },
		b -> new MaterialsDataPayload(b.readUtf(900_000), b.readBoolean()));
	@Override public Type<? extends CustomPacketPayload> type() { return ID; }
}
