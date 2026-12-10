package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

public record ProjectPlacementPayload(
	String projectName,
	String dimension,
	int x,
	int y,
	int z,
	String rotation,
	String mirror
) implements CustomPacketPayload {
	public static final Type<ProjectPlacementPayload> ID = new Type<>(Carpet428.id("project_placement"));
	public static final StreamCodec<RegistryFriendlyByteBuf, ProjectPlacementPayload> CODEC = StreamCodec.ofMember(
		(p, b) -> {
			b.writeUtf(p.projectName, 64);
			b.writeUtf(p.dimension, 128);
			b.writeInt(p.x);
			b.writeInt(p.y);
			b.writeInt(p.z);
			b.writeUtf(p.rotation, 32);
			b.writeUtf(p.mirror, 32);
		},
		b -> new ProjectPlacementPayload(
			b.readUtf(64),
			b.readUtf(128),
			b.readInt(),
			b.readInt(),
			b.readInt(),
			b.readUtf(32),
			b.readUtf(32)
		)
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return ID;
	}
}
