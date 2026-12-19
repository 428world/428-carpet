package smp.carpet428.mixin.client;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import com.mojang.blaze3d.platform.InputConstants;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import smp.carpet428.client.DockOverlay428;
import smp.carpet428.client.GuiScale428;
import smp.carpet428.client.ScreenKeybinds;

@Mixin(MouseHandler.class)
public abstract class MouseMixin {
    @Shadow @Final private Minecraft minecraft;

    @Inject(method = "turnPlayer", at = @At("HEAD"), cancellable = true)
    private void carpet428$freezeCameraWhenDockOpen(double timeDelta, CallbackInfo ci) {
        if (DockOverlay428.isVisible()) {
            ci.cancel();
        }
    }

    @Inject(method = "onButton", at = @At("HEAD"), cancellable = true)
    private void carpet428$handleDockMouseClick(long window, MouseButtonInfo info, int action, CallbackInfo ci) {
        int button = info.button();
        if (!DockOverlay428.isVisible()) return;
        // Si el dock se abre con un botón del ratón, hay que enterarse de que se suelta o no se cerraría nunca.
        InputConstants.Key key = InputConstants.Type.MOUSE.getOrCreate(button);
        if (window == this.minecraft.getWindow().handle() && ScreenKeybinds.dockKey().matches(key)) {
            KeyMapping.set(key, action != InputConstants.RELEASE);
            ci.cancel();
            return;
        }
        if (window == this.minecraft.getWindow().handle() && button == InputConstants.MOUSE_BUTTON_LEFT && action == InputConstants.PRESS) {
            double mx = GuiScale428.hudMouseX(this.minecraft);
            double my = GuiScale428.hudMouseY(this.minecraft);
            DockOverlay428.handleClick(mx, my);
        }
        ci.cancel();
    }

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void carpet428$handleDockMouseScroll(long window, double horizontal, double vertical, CallbackInfo ci) {
        if (!DockOverlay428.isVisible()) return;
        if (window == this.minecraft.getWindow().handle() && vertical != 0.0) {
            double mx = GuiScale428.hudMouseX(this.minecraft);
            double my = GuiScale428.hudMouseY(this.minecraft);
            DockOverlay428.handleScroll(mx, my, vertical);
        }
        ci.cancel();
    }
}
