package smp.carpet428.mixin;

import net.minecraft.block.entity.HopperBlockEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import smp.carpet428.Carpet428Settings;
import smp.carpet428.shulker.ShulkerStackHelper;

@Mixin(HopperBlockEntity.class)
public class HopperBlockEntityMixin {
    @Inject(method = "canMergeItems", at = @At("HEAD"), cancellable = true)
    private static void carpet428$neverStackShulkersInHopper(ItemStack first, ItemStack second, CallbackInfoReturnable<Boolean> cir) {
        if (Carpet428Settings.aeStackableShulkersFixes && ShulkerStackHelper.isShulkerBox(first)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "extract(Lnet/minecraft/inventory/Inventory;Lnet/minecraft/entity/ItemEntity;)Z", at = @At("HEAD"), cancellable = true)
    private static void carpet428$extractSingleShulkerFromGround(Inventory to, ItemEntity itemEntity, CallbackInfoReturnable<Boolean> cir) {
        if (!Carpet428Settings.aeStackableShulkersFixes || itemEntity == null) return;
        ItemStack stack = itemEntity.getStack();
        if (stack.getCount() <= 1 || !ShulkerStackHelper.isShulkerBox(stack)) return;

        ItemStack single = stack.copyWithCount(1);
        ItemStack remainder = HopperBlockEntity.transfer(null, to, single, null);
        if (remainder.isEmpty()) {
            ItemStack updated = stack.copy();
            updated.decrement(1);
            if (updated.isEmpty()) {
                itemEntity.setStack(ItemStack.EMPTY);
                itemEntity.discard();
            } else {
                itemEntity.setStack(updated);
            }
            cir.setReturnValue(true);
        } else {
            cir.setReturnValue(false);
        }
    }
}
