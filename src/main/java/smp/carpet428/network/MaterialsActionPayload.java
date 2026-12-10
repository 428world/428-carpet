package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

public record MaterialsActionPayload(String listName, String itemId, String player, boolean claim) implements CustomPacketPayload {
	public static final Type<MaterialsActionPayload> ID = new Type<>(Carpet428.id("materials_action"));
	public static final StreamCodec<RegistryFriendlyByteBuf, MaterialsActionPayload> CODEC = StreamCodec.ofMember(
		(p, b) -> { b.writeUtf(p.listName, 80); b.writeUtf(p.itemId, 128); b.writeUtf(p.player, 32); b.writeBoolean(p.claim); },
		b -> new MaterialsActionPayload(b.readUtf(80), b.readUtf(128), b.readUtf(32), b.readBoolean()));
	@Override public Type<? extends CustomPacketPayload> type() { return ID; }
}
