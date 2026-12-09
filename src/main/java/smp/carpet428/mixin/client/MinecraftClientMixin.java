package smp.carpet428.mixin.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.util.Window;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import smp.carpet428.client.GuiScale428;
import smp.carpet428.client.Menu428Screen;

/** Fuerza la escala fija del mod mientras hay abierta una pantalla suya. */
@Mixin(MinecraftClient.class)
public abstract class MinecraftClientMixin {
    @Shadow @Final private Window window;
    @Shadow @Nullable public Screen currentScreen;

    /** Esc en una pantalla del mod abierta desde el menú 428 vuelve al menú en vez de cerrar. */
    @Inject(method = "setScreen", at = @At("HEAD"), cancellable = true)
    private void carpet428$backToMenu(@Nullable Screen screen, CallbackInfo ci) {
        Screen target = Menu428Screen.redirect(this.currentScreen, screen);
        if (target == null) return;
        ci.cancel();
        ((MinecraftClient) (Object) this).setScreen(target);
    }

    @Inject(method = "setScreen", at = @At("HEAD"))
    private void carpet428$applyScaleForScreen(@Nullable Screen screen, CallbackInfo ci) {
        MinecraftClient self = (MinecraftClient) (Object) this;
        if (!GuiScale428.isModScreen(screen) && !GuiScale428.isModScreen(this.currentScreen)) return;
        int target = GuiScale428.scaleFor(self, screen);
        if (target != this.window.getScaleFactor()) {
            this.window.setScaleFactor(target);
        }
    }

    @Inject(method = "onResolutionChanged", at = @At("TAIL"))
    private void carpet428$keepScaleOnResize(CallbackInfo ci) {
        if (!GuiScale428.isModScreen(this.currentScreen)) return;
        MinecraftClient self = (MinecraftClient) (Object) this;
        int target = GuiScale428.scaleFor(self, this.currentScreen);
        if (target != this.window.getScaleFactor()) {
            this.window.setScaleFactor(target);
            this.currentScreen.resize(self, this.window.getScaledWidth(), this.window.getScaledHeight());
        }
    }
}
