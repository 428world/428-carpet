package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

public record ProjectUploadPayload(
	String name,
	byte[] bytes,
	boolean hasPlacement,
	String dimension,
	int x,
	int y,
	int z,
	String rotation,
	String mirror
) implements CustomPacketPayload {
	public static final Type<ProjectUploadPayload> ID = new Type<>(Carpet428.id("project_upload"));
	public static final StreamCodec<RegistryFriendlyByteBuf, ProjectUploadPayload> CODEC = StreamCodec.ofMember(
		(p, b) -> {
			b.writeUtf(p.name, 64);
			b.writeByteArray(p.bytes);
			b.writeBoolean(p.hasPlacement);
			b.writeUtf(p.dimension, 128);
			b.writeInt(p.x);
			b.writeInt(p.y);
			b.writeInt(p.z);
			b.writeUtf(p.rotation, 32);
			b.writeUtf(p.mirror, 32);
		},
		b -> new ProjectUploadPayload(
			b.readUtf(64),
			b.readByteArray(1_048_576),
			b.readBoolean(),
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
