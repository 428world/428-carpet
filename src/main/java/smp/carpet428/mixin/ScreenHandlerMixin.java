package smp.carpet428.mixin;

import net.minecraft.util.Mth;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import smp.carpet428.Carpet428Settings;
import smp.carpet428.shulker.ShulkerStackHelper;

@Mixin(value = AbstractContainerMenu.class, priority = 500)
public class ScreenHandlerMixin {
    @Inject(method = "getRedstoneSignalFromContainer(Lnet/minecraft/world/Container;)I", at = @At("HEAD"), cancellable = true)
    private static void carpet428$shulkerComparatorOutput(Container inventory, CallbackInfoReturnable<Integer> cir) {
        if (!Carpet428Settings.aeStackableShulkersFixes || inventory == null) {
            return;
        }

        boolean hasEmptyShulker = false;
        boolean hasStackedEmptyShulker = false;
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (ShulkerStackHelper.isEmptyShulker(stack)) {
                hasEmptyShulker = true;
                if (stack.getCount() > 1) {
                    hasStackedEmptyShulker = true;
                    break;
                }
            }
        }

        // If at least one slot has stacked empty shulkers (count > 1), use stackable (64) format.
        if (!hasEmptyShulker || hasStackedEmptyShulker) {
            return;
        }

        // Otherwise (only unstacked empty shulkers), keep vanilla non-stackable (1) signal strength.
        float f = 0.0F;
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (!stack.isEmpty()) {
                int itemMax = ShulkerStackHelper.isEmptyShulker(stack) ? 1 : stack.getMaxStackSize();
                int denom = Math.max(1, Math.min(inventory.getMaxStackSize(), itemMax));
                f += (float) stack.getCount() / (float) denom;
            }
        }
        f /= (float) Math.max(1, inventory.getContainerSize());
        cir.setReturnValue(Mth.lerpDiscrete(f, 0, 15));
    }
}
