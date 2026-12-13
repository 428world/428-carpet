package smp.carpet428.mixin;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import smp.carpet428.stats.PlayerRegistryStore;

@Mixin(PlayerList.class)
public abstract class PlayerManagerMixin {
    @Shadow
    @Final
    private MinecraftServer server;

    @Inject(method = "save", at = @At("RETURN"))
    private void carpet428$onSavePlayerData(ServerPlayer player, CallbackInfo ci) {
        PlayerRegistryStore.refreshPlayer(this.server, player);
    }
}
