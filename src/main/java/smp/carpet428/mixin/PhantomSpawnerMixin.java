package smp.carpet428.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.levelgen.PhantomSpawner;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import smp.carpet428.Carpet428Settings;

@Mixin(PhantomSpawner.class)
public class PhantomSpawnerMixin {
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void carpet428$applyPhantomSpawningRule(ServerLevel world, boolean spawnEnemies, CallbackInfo ci) {
        String mode = Carpet428Settings.phantomSpawning;
        if ("vanilla".equals(mode)) {
            return;
        }

        if ("disable".equals(mode)) {
            ci.cancel();
            return;
        }

        if ("mobcap".equals(mode) && spawnEnemies) {
            var spawnInfo = world.getChunkSource().getLastSpawnState();
            if (spawnInfo != null && !((SpawnHelperInfoAccessor) spawnInfo).carpet428$invokeIsBelowCap(MobCategory.MONSTER)) {
                ci.cancel();
            }
        }
    }
}
