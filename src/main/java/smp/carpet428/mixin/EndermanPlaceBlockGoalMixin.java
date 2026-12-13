package smp.carpet428.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import smp.carpet428.Carpet428Settings;

@Mixin(targets = "net.minecraft.world.entity.monster.Enderman$EndermanLeaveBlockGoal")
public abstract class EndermanPlaceBlockGoalMixin {
    @Inject(method = "canUse", at = @At("HEAD"), cancellable = true)
    private void carpet428$disablePlace(CallbackInfoReturnable<Boolean> cir) {
        if (!"vanilla".equals(Carpet428Settings.endermanGriefing)) {
            cir.setReturnValue(false);
        }
    }
}
