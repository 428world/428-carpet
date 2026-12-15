package smp.carpet428.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import smp.carpet428.carefulbreak.CarefulBreakStore;

@Mixin(Block.class)
public abstract class BlockMixin {
    @WrapOperation(
        method = "playerDestroy",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/Block;dropResources(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/entity/BlockEntity;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/item/ItemStack;)V"
        )
    )
    private void carpet428$carefulBreakToInventory(
        BlockState state,
        Level world,
        BlockPos pos,
        @Nullable BlockEntity blockEntity,
        @Nullable Entity entity,
        ItemStack tool,
        Operation<Void> original
    ) {
        if (world instanceof ServerLevel serverWorld
            && entity instanceof ServerPlayer player
            && CarefulBreakStore.shouldCollect(player)) {
            for (ItemStack drop : Block.getDrops(state, serverWorld, pos, blockEntity, player, tool)) {
                player.getInventory().add(drop);
                if (!drop.isEmpty()) {
                    Block.popResource(serverWorld, pos, drop);
                }
            }
            player.inventoryMenu.broadcastChanges();
            state.spawnAfterBreak(serverWorld, pos, tool, true, player);
            return;
        }
        original.call(state, world, pos, blockEntity, entity, tool);
    }
}
