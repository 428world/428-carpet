package smp.carpet428.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stat;
import net.minecraft.stats.StatsCounter;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import smp.carpet428.stats.ScoreboardConfigStore;

@Mixin(StatsCounter.class)
public abstract class StatHandlerMixin {
    @Inject(method = "increment", at = @At("TAIL"))
    private void carpet428$onIncreaseStat(Player player, Stat<?> stat, int amount, CallbackInfo ci) {
        if (amount > 0 && player instanceof ServerPlayer serverPlayer) {
            ScoreboardConfigStore.onStatIncrease(serverPlayer, stat, amount);
        }
    }
}
