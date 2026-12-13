package smp.carpet428.mixin.client;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(AbstractContainerScreen.class)
public interface HandledScreenAccessor {
    @Accessor("leftPos") int carpet428$getX();
    @Accessor("topPos") int carpet428$getY();
    @Accessor("imageWidth") int carpet428$getBackgroundWidth();
    @Accessor("imageHeight") int carpet428$getBackgroundHeight();
}
