package smp.carpet428.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.function.BooleanSupplier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import smp.carpet428.Carpet428Settings;
import smp.carpet428.util.UpdateSuppressionException;

@Mixin(MinecraftServer.class)
public abstract class MinecraftServerMixin {
    @WrapOperation(
        method = "tickChildren",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;tick(Ljava/util/function/BooleanSupplier;)V"
        )
    )
    private void carpet428$catchWorldTickUpdateSuppression(
        ServerLevel serverWorld,
        BooleanSupplier shouldKeepTicking,
        Operation<Void> original
    ) {
        if ("false".equals(Carpet428Settings.updateSuppressionCrashFix)) {
            original.call(serverWorld, shouldKeepTicking);
            return;
        }
        try {
            original.call(serverWorld, shouldKeepTicking);
        } catch (UpdateSuppressionException e) {
            UpdateSuppressionException.handle((MinecraftServer) (Object) this, e);
        }
    }
}
