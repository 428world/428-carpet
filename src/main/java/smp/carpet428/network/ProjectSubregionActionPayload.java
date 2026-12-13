package smp.carpet428.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

public record ProjectSubregionActionPayload(String projectName, String subregionName, String action) implements CustomPacketPayload {
	public static final Type<ProjectSubregionActionPayload> ID = new Type<>(Carpet428.id("project_subregion_action"));
	public static final StreamCodec<RegistryFriendlyByteBuf, ProjectSubregionActionPayload> CODEC = StreamCodec.ofMember(
		(p, b) -> {
			b.writeUtf(p.projectName, 64);
			b.writeUtf(p.subregionName, 128);
			b.writeUtf(p.action, 32);
		},
		b -> new ProjectSubregionActionPayload(b.readUtf(64), b.readUtf(128), b.readUtf(32))
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return ID;
	}
}
