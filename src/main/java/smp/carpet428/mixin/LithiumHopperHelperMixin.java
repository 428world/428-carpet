package smp.carpet428.mixin;

import net.minecraft.core.Direction;
import net.minecraft.world.Container;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import smp.carpet428.Carpet428Settings;
import smp.carpet428.shulker.ShulkerStackHelper;

@Pseudo
@Mixin(targets = "net.caffeinemc.mods.lithium.common.hopper.HopperHelper", remap = false)
public class LithiumHopperHelperMixin {
    @Inject(
        method = "tryMoveSingleItem(Lnet/minecraft/world/Container;Lnet/minecraft/world/WorldlyContainer;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemStack;ILnet/minecraft/core/Direction;)Z",
        at = @At("HEAD"),
        cancellable = true
    )
    private static void carpet428$neverStackShulkersInLithiumHopper(
        Container to,
        WorldlyContainer toSided,
        ItemStack transferStack,
        ItemStack transferChecker,
        int targetSlot,
        Direction fromDirection,
        CallbackInfoReturnable<Boolean> cir
    ) {
        if (!Carpet428Settings.aeStackableShulkersFixes) {
            return;
        }
        if (ShulkerStackHelper.isShulkerBox(transferStack) && !to.getItem(targetSlot).isEmpty()) {
            cir.setReturnValue(false);
        }
    }
}
