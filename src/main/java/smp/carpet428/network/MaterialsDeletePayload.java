package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

public record MaterialsDeletePayload(String listName) implements CustomPacketPayload {
	public static final Type<MaterialsDeletePayload> ID = new Type<>(Carpet428.id("materials_delete"));
	public static final StreamCodec<RegistryFriendlyByteBuf, MaterialsDeletePayload> CODEC = StreamCodec.ofMember(
		(p, b) -> b.writeUtf(p.listName, 80),
		b -> new MaterialsDeletePayload(b.readUtf(80)));
	@Override public Type<? extends CustomPacketPayload> type() { return ID; }
}
