package smp.carpet428.mixin;

import net.minecraft.entity.SpawnGroup;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.spawner.PhantomSpawner;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import smp.carpet428.Carpet428Settings;

@Mixin(PhantomSpawner.class)
public class PhantomSpawnerMixin {
    @Inject(method = "spawn", at = @At("HEAD"), cancellable = true)
    private void carpet428$applyPhantomSpawningRule(ServerWorld world, boolean spawnMonsters, boolean spawnAnimals, CallbackInfo ci) {
        String mode = Carpet428Settings.phantomSpawning;
        if ("vanilla".equals(mode)) {
            return;
        }

        if ("disable".equals(mode)) {
            ci.cancel();
            return;
        }

        if ("mobcap".equals(mode) && spawnMonsters) {
            var spawnInfo = world.getChunkManager().getSpawnInfo();
            if (spawnInfo != null && !((SpawnHelperInfoAccessor) spawnInfo).carpet428$invokeIsBelowCap(SpawnGroup.MONSTER)) {
                ci.cancel();
            }
        }
    }
}
