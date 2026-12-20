package smp.carpet428.mixin.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.network.protocol.game.ClientboundSetDefaultSpawnPositionPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import smp.carpet428.bot.BotInventoryScreenHandler;
import smp.carpet428.bot.BotOpenData;
import smp.carpet428.client.Carpet428Client;
import smp.carpet428.client.BotInventoryScreen;
import smp.carpet428.client.ConexionActual;

@Mixin(ClientPacketListener.class)
public abstract class ClientPlayNetworkHandlerMixin {
    /** Al final: lo de antes puede ser aún el hilo de red, que solo reenvía el paquete al del juego. */
    @Inject(method = "handleSetSpawn", at = @At("TAIL"))
    private void carpet428$worldSpawn(ClientboundSetDefaultSpawnPositionPacket packet, CallbackInfo ci) {
        ConexionActual.onSpawn((ClientPacketListener) (Object) this, packet.respawnData());
    }

    @Inject(
        method = "handleOpenScreen",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/MenuScreens;create(Lnet/minecraft/world/inventory/MenuType;Lnet/minecraft/client/Minecraft;ILnet/minecraft/network/chat/Component;)V"
        ),
        cancellable = true
    )
    private void carpet428$openBotInventoryScreen(ClientboundOpenScreenPacket packet, CallbackInfo ci) {
        BotOpenData data = Carpet428Client.consumePendingBotOpen(packet.getContainerId());
        if (data == null) return;
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) return;
        BotInventoryScreenHandler handler = new BotInventoryScreenHandler(packet.getContainerId(), client.player.getInventory(), data);
        client.player.containerMenu = handler;
        client.gui.setScreen(new BotInventoryScreen(handler, client.player.getInventory(), packet.getTitle()));
        ci.cancel();
    }
}
