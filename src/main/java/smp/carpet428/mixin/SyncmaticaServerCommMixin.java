package smp.carpet428.mixin;

import ch.endte.syncmatica.communication.ExchangeTarget;
import ch.endte.syncmatica.communication.ServerCommunicationManager;
import ch.endte.syncmatica.network.PacketType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import smp.carpet428.compat.syncmatica.SyncmaticaActors;

import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;

/** Apunta quién quita un placement de Syncmatica, para el puente con Proyectos. Solo se aplica con Syncmatica. */
@Pseudo
@Mixin(targets = "ch.endte.syncmatica.communication.ServerCommunicationManager", remap = false)
public abstract class SyncmaticaServerCommMixin {
	@Inject(method = "handle", at = @At("HEAD"), remap = false)
	private void carpet428$recordRemover(ExchangeTarget source, PacketType type, FriendlyByteBuf packet, CallbackInfo ci) {
		if (type != PacketType.REMOVE_SYNCMATIC || packet == null || packet.readableBytes() < 16) return;
		try {
			int at = packet.readerIndex();
			UUID id = new UUID(packet.getLong(at), packet.getLong(at + 8));
			SyncmaticaActors.recordRemoval(id, ((ServerCommunicationManager) (Object) this).getGameProfile(source));
		} catch (Throwable ignored) {
		}
	}
}
