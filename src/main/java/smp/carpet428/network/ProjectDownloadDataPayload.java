package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

public record ProjectDownloadDataPayload(
	String projectName,
	byte[] bytes,
	boolean hasPlacement,
	String dimension,
	int x,
	int y,
	int z,
	String rotation,
	String mirror,
	boolean loadInLitematica,
	String subregionsJson
) implements CustomPacketPayload {
	public static final Type<ProjectDownloadDataPayload> ID = new Type<>(Carpet428.id("project_download_data"));
	public static final StreamCodec<RegistryFriendlyByteBuf, ProjectDownloadDataPayload> CODEC = StreamCodec.ofMember(
		(p, b) -> {
			b.writeUtf(p.projectName, 64);
			b.writeByteArray(p.bytes);
			b.writeBoolean(p.hasPlacement);
			b.writeUtf(p.dimension, 128);
			b.writeInt(p.x);
			b.writeInt(p.y);
			b.writeInt(p.z);
			b.writeUtf(p.rotation, 32);
			b.writeUtf(p.mirror, 32);
			b.writeBoolean(p.loadInLitematica);
			b.writeUtf(p.subregionsJson != null ? p.subregionsJson : "[]", 262144);
		},
		b -> new ProjectDownloadDataPayload(
			b.readUtf(64),
			b.readByteArray(1_048_576),
			b.readBoolean(),
			b.readUtf(128),
			b.readInt(),
			b.readInt(),
			b.readInt(),
			b.readUtf(32),
			b.readUtf(32),
			b.readBoolean(),
			b.readUtf(262144)
		)
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return ID;
	}
}
