package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

public record ExplorationMapMaxRequestsPayload(int value) implements CustomPacketPayload {
	public static final Type<ExplorationMapMaxRequestsPayload> ID = new Type<>(Carpet428.id("exploration_map_max_requests"));
	public static final StreamCodec<RegistryFriendlyByteBuf, ExplorationMapMaxRequestsPayload> CODEC = StreamCodec.ofMember(
		(payload, buffer) -> buffer.writeVarInt(payload.value),
		buffer -> new ExplorationMapMaxRequestsPayload(Math.clamp(buffer.readVarInt(), 1, 64)));
	@Override public Type<? extends CustomPacketPayload> type() { return ID; }
}
