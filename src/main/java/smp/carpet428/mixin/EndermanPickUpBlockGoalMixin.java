package smp.carpet428.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import smp.carpet428.Carpet428Settings;

@Mixin(targets = "net.minecraft.world.entity.monster.Enderman$EndermanTakeBlockGoal")
public abstract class EndermanPickUpBlockGoalMixin {
    @Inject(method = "canUse", at = @At("HEAD"), cancellable = true)
    private void carpet428$disablePickUp(CallbackInfoReturnable<Boolean> cir) {
        if ("disable".equals(Carpet428Settings.endermanGriefing)) {
            cir.setReturnValue(false);
        }
    }

    @WrapOperation(
        method = "tick",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;is(Lnet/minecraft/tags/TagKey;)Z"
        )
    )
    private boolean carpet428$filterFarmPickUp(BlockState state, TagKey<Block> tag, Operation<Boolean> original) {
        if (!original.call(state, tag)) {
            return false;
        }
        if ("farm_only".equals(Carpet428Settings.endermanGriefing) && BlockTags.ENDERMAN_HOLDABLE.equals(tag)) {
            return carpet428$isFarmCropBlock(state);
        }
        return true;
    }

    @Unique
    private static boolean carpet428$isFarmCropBlock(BlockState state) {
        return state.is(Blocks.MELON)
            || state.is(Blocks.PUMPKIN)
            || state.is(Blocks.CARVED_PUMPKIN)
            || state.is(Blocks.CACTUS)
            || state.is(Blocks.BROWN_MUSHROOM)
            || state.is(Blocks.RED_MUSHROOM)
            || state.is(Blocks.CRIMSON_FUNGUS)
            || state.is(Blocks.WARPED_FUNGUS);
    }
}
