package smp.carpet428.mixin.client;

import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import smp.carpet428.client.GuiScale428;

/** Mantiene la escala fija del mod al cambiar el tamaño de la ventana con una pantalla suya abierta. */
@Mixin(Minecraft.class)
public abstract class MinecraftClientMixin {
    @Shadow @Final private Window window;

    @Inject(method = "resizeGui", at = @At("TAIL"))
    private void carpet428$keepScaleOnResize(CallbackInfo ci) {
        Minecraft self = (Minecraft) (Object) this;
        Screen screen = self.gui.screen();
        if (!GuiScale428.isModScreen(screen)) return;
        int target = GuiScale428.scaleFor(self, screen);
        if (target != this.window.getGuiScale()) {
            this.window.setGuiScale(target);
            screen.resize(this.window.getGuiScaledWidth(), this.window.getGuiScaledHeight());
        }
    }
}
