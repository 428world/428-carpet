package smp.carpet428.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.redstone.NeighborUpdater;
import net.minecraft.world.level.redstone.Orientation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;
import smp.carpet428.Carpet428Settings;
import smp.carpet428.util.UpdateSuppressionException;

@Mixin(NeighborUpdater.class)
public interface NeighborUpdaterMixin {
    @Inject(
        method = "executeUpdate",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/CrashReport;forThrowable(Ljava/lang/Throwable;Ljava/lang/String;)Lnet/minecraft/CrashReport;"
        ),
        locals = LocalCapture.CAPTURE_FAILHARD
    )
    private static void carpet428$catchUpdateSuppression(
        Level world,
        BlockState state,
        BlockPos pos,
        Block sourceBlock,
        Orientation wireOrientation,
        boolean notify,
        CallbackInfo ci,
        Throwable throwable
    ) {
        if (!"false".equals(Carpet428Settings.updateSuppressionCrashFix)
            && UpdateSuppressionException.isSuppression(throwable)) {
            throw new UpdateSuppressionException(world, pos, throwable);
        }
    }
}
