package smp.carpet428.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import smp.carpet428.Carpet428;

public record ProjectDownloadRequestPayload(String projectName, boolean loadInLitematica) implements CustomPayload {
	public static final Id<ProjectDownloadRequestPayload> ID = new Id<>(Carpet428.id("project_download_req"));
	public static final PacketCodec<RegistryByteBuf, ProjectDownloadRequestPayload> CODEC = PacketCodec.of(
		(p, b) -> {
			b.writeString(p.projectName, 64);
			b.writeBoolean(p.loadInLitematica);
		},
		b -> new ProjectDownloadRequestPayload(b.readString(64), b.readBoolean())
	);

	@Override
	public Id<? extends CustomPayload> getId() {
		return ID;
	}
}
