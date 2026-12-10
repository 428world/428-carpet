package smp.carpet428.shulker;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.ShulkerBoxBlock;

public final class ShulkerStackHelper {
    private ShulkerStackHelper() {
    }

    public static boolean isShulkerBox(ItemStack stack) {
        return stack != null
            && !stack.isEmpty()
            && stack.getItem() instanceof BlockItem blockItem
            && blockItem.getBlock() instanceof ShulkerBoxBlock;
    }

    public static boolean isEmptyShulker(ItemStack stack) {
        if (!isShulkerBox(stack)) {
            return false;
        }
        ItemContainerContents container = stack.get(DataComponents.CONTAINER);
        return container == null || !container.nonEmptyItems().iterator().hasNext();
    }
}
