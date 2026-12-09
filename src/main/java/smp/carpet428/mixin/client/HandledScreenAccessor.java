package smp.carpet428.mixin.client;

import net.minecraft.client.gui.screen.ingame.HandledScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(HandledScreen.class)
public interface HandledScreenAccessor {
    @Accessor("x") int carpet428$getX();
    @Accessor("y") int carpet428$getY();
    @Accessor("backgroundWidth") int carpet428$getBackgroundWidth();
    @Accessor("backgroundHeight") int carpet428$getBackgroundHeight();
}
