package smp.carpet428.mixin.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.Mouse;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import smp.carpet428.client.DockOverlay428;
import smp.carpet428.client.GuiScale428;

@Mixin(Mouse.class)
public abstract class MouseMixin {
    @Shadow @Final private MinecraftClient client;

    @Inject(method = "updateMouse", at = @At("HEAD"), cancellable = true)
    private void carpet428$freezeCameraWhenDockOpen(double timeDelta, CallbackInfo ci) {
        if (DockOverlay428.isVisible()) {
            ci.cancel();
        }
    }

    @Inject(method = "onMouseButton", at = @At("HEAD"), cancellable = true)
    private void carpet428$handleDockMouseClick(long window, int button, int action, int mods, CallbackInfo ci) {
        if (!DockOverlay428.isVisible()) return;
        if (window == this.client.getWindow().getHandle() && button == GLFW.GLFW_MOUSE_BUTTON_LEFT && action == GLFW.GLFW_PRESS) {
            double mx = GuiScale428.hudMouseX(this.client);
            double my = GuiScale428.hudMouseY(this.client);
            DockOverlay428.handleClick(mx, my);
        }
        ci.cancel();
    }

    @Inject(method = "onMouseScroll", at = @At("HEAD"), cancellable = true)
    private void carpet428$handleDockMouseScroll(long window, double horizontal, double vertical, CallbackInfo ci) {
        if (!DockOverlay428.isVisible()) return;
        if (window == this.client.getWindow().getHandle() && vertical != 0.0) {
            double mx = GuiScale428.hudMouseX(this.client);
            double my = GuiScale428.hudMouseY(this.client);
            DockOverlay428.handleScroll(mx, my, vertical);
        }
        ci.cancel();
    }
}
