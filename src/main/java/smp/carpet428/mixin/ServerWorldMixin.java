package smp.carpet428.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import smp.carpet428.Carpet428Settings;
import smp.carpet428.materials.MaterialsStore;
import smp.carpet428.perimeters.PerimeterScanner;

@Mixin(net.minecraft.server.level.ServerLevel.class)
public class ServerWorldMixin {
    @Redirect(
        method = "tickPrecipitation",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/biome/Biome;shouldFreeze(Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;)Z"
        )
    )
    private boolean carpet428$applyNaturalIceFormationRule(Biome biome, LevelReader world, BlockPos pos) {
        return Carpet428Settings.naturalIceFormation && biome.shouldFreeze(world, pos);
    }

    @Inject(method = "updatePOIOnBlockStateChange", at = @At("HEAD"))
    private void carpet428$trackPerimeterDirtyChunk(BlockPos pos, BlockState oldBlock, BlockState newBlock, CallbackInfo ci) {
        ServerLevel self = (ServerLevel) (Object) this;
        PerimeterScanner.onBlockStateChange(self, pos, oldBlock, newBlock);
        MaterialsStore.onWorldBlockChanged(self, pos, oldBlock, newBlock);
    }
}
