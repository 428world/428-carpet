package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

public record ProjectDownloadRequestPayload(String projectName, boolean loadInLitematica) implements CustomPacketPayload {
	public static final Type<ProjectDownloadRequestPayload> ID = new Type<>(Carpet428.id("project_download_req"));
	public static final StreamCodec<RegistryFriendlyByteBuf, ProjectDownloadRequestPayload> CODEC = StreamCodec.ofMember(
		(p, b) -> {
			b.writeUtf(p.projectName, 64);
			b.writeBoolean(p.loadInLitematica);
		},
		b -> new ProjectDownloadRequestPayload(b.readUtf(64), b.readBoolean())
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return ID;
	}
}
