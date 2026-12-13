package smp.carpet428.mixin;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import smp.carpet428.mining.MiningRuleHandler;

@Mixin(Player.class)
public class PlayerEntityMixin {
    @Inject(method = "getDestroySpeed", at = @At("RETURN"), cancellable = true)
    private void carpet428$applyMiningRules(BlockState state, CallbackInfoReturnable<Float> cir) {
        Player player = (Player) (Object) this;
        ItemStack stack = player.getMainHandItem();
        float originalSpeed = cir.getReturnValueF();
        cir.setReturnValue(MiningRuleHandler.getMiningSpeed(player, state, stack, originalSpeed));
    }
}
