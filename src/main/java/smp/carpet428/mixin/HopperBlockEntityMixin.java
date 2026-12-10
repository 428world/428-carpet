package smp.carpet428.mixin;

import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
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

    @Inject(method = "addItem(Lnet/minecraft/world/Container;Lnet/minecraft/world/entity/item/ItemEntity;)Z", at = @At("HEAD"), cancellable = true)
    private static void carpet428$extractSingleShulkerFromGround(Container to, ItemEntity itemEntity, CallbackInfoReturnable<Boolean> cir) {
        if (!Carpet428Settings.aeStackableShulkersFixes || itemEntity == null) return;
        ItemStack stack = itemEntity.getItem();
        if (stack.getCount() <= 1 || !ShulkerStackHelper.isShulkerBox(stack)) return;

        ItemStack single = stack.copyWithCount(1);
        ItemStack remainder = HopperBlockEntity.addItem(null, to, single, null);
        if (remainder.isEmpty()) {
            ItemStack updated = stack.copy();
            updated.shrink(1);
            if (updated.isEmpty()) {
                itemEntity.setItem(ItemStack.EMPTY);
                itemEntity.discard();
            } else {
                itemEntity.setItem(updated);
            }
            cir.setReturnValue(true);
        } else {
            cir.setReturnValue(false);
        }
    }
}
