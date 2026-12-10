package smp.carpet428.mixin;

import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.NaturalSpawner;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(NaturalSpawner.SpawnState.class)
public interface SpawnHelperInfoAccessor {
    @Invoker("canSpawnForCategoryGlobal")
    boolean carpet428$invokeIsBelowCap(MobCategory group);
}
