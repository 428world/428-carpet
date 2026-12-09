package smp.carpet428.mixin;

import net.minecraft.server.network.ServerPlayNetworkHandler;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import smp.carpet428.Carpet428Settings;

@Mixin(ServerPlayNetworkHandler.class)
public class ServerPlayNetworkHandlerMixin {
    @Shadow @Final public ServerPlayerEntity player;

    @Inject(method = "shouldCheckMovement", at = @At("HEAD"), cancellable = true)
    private void carpet428$allowUnlimitedPlayerSpeed(boolean elytra, CallbackInfoReturnable<Boolean> cir) {
        if (Carpet428Settings.allowUnlimitedPlayerSpeed) {
            cir.setReturnValue(false);
        }
    }
}
