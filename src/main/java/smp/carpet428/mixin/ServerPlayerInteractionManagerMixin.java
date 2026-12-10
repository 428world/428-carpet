package smp.carpet428.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayerGameMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerPlayerGameMode.class)
public class ServerPlayerInteractionManagerMixin {
    @Inject(method = "destroyBlock", at = @At("HEAD"))
    private void carpet428$beforeTryBreakBlock(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        smp.carpet428.stats.ScoreboardConfigStore.setBlockPos(pos);
    }

    @Inject(method = "destroyBlock", at = @At("RETURN"))
    private void carpet428$afterTryBreakBlock(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        smp.carpet428.stats.ScoreboardConfigStore.clearBlockPos();
    }
}
