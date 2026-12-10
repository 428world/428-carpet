package smp.carpet428.mixin.client;

import net.minecraft.client.Keyboard;
import net.minecraft.client.MinecraftClient;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import smp.carpet428.client.DockOverlay428;
import smp.carpet428.client.Menu428Screen;

/** Teclas del dock: Esc cierra el dock fijado y el Tab que lo abrió no se cuela en la pantalla elegida. */
@Mixin(Keyboard.class)
public abstract class KeyboardMixin {
    @Shadow @Final private MinecraftClient client;

    /** Marca la pulsación de Esc para que el menú 428 sepa que hay que volver atrás. */
    @Inject(method = "onKey", at = @At("HEAD"))
    private void carpet428$markEsc(long window, int key, int scancode, int action, int modifiers, CallbackInfo ci) {
        if (key == GLFW.GLFW_KEY_ESCAPE && action == GLFW.GLFW_PRESS) Menu428Screen.beginEsc();
        else Menu428Screen.endEsc();
    }

    @Inject(method = "onKey", at = @At("RETURN"))
    private void carpet428$unmarkEsc(long window, int key, int scancode, int action, int modifiers, CallbackInfo ci) {
        Menu428Screen.endEsc();
    }

    @Inject(method = "onKey", at = @At("HEAD"), cancellable = true)
    private void carpet428$closePinnedDock(long window, int key, int scancode, int action, int modifiers, CallbackInfo ci) {
        if (key != GLFW.GLFW_KEY_ESCAPE || this.client.currentScreen != null || !DockOverlay428.isPinned()) return;
        if (window != this.client.getWindow().getHandle()) return;
        if (action == GLFW.GLFW_PRESS) DockOverlay428.closePinned(this.client);
        ci.cancel();
    }

    /** Con el dock abierto, 1-9 y 0 abren el apartado con ese número en vez de cambiar de slot. */
    @Inject(method = "onKey", at = @At("HEAD"), cancellable = true)
    private void carpet428$dockHotkeys(long window, int key, int scancode, int action, int modifiers, CallbackInfo ci) {
        if (key < GLFW.GLFW_KEY_0 || key > GLFW.GLFW_KEY_9 || action == GLFW.GLFW_RELEASE) return;
        if (window != this.client.getWindow().getHandle() || this.client.currentScreen != null || !DockOverlay428.isVisible()) return;
        if (action == GLFW.GLFW_PRESS) DockOverlay428.handleHotkey(this.client, key - GLFW.GLFW_KEY_0);
        ci.cancel();
    }

    /**
     * Si se abrió una pantalla desde el dock con Tab aún pulsado, ese Tab no llega a la pantalla
     * (si no, la autorrepetición va saltando entre botones). Vuelve a contar al soltarlo y pulsarlo otra vez.
     */
    @Inject(method = "onKey", at = @At("HEAD"), cancellable = true)
    private void carpet428$ignoreHeldDockKey(long window, int key, int scancode, int action, int modifiers, CallbackInfo ci) {
        if (!DockOverlay428.ignoringHeldKey() || window != this.client.getWindow().getHandle()) return;
        if (!this.client.options.playerListKey.matchesKey(key, scancode)) return;
        if (action == GLFW.GLFW_RELEASE) {
            DockOverlay428.releaseHeldKey();
            return;
        }
        if (this.client.currentScreen != null) ci.cancel();
    }
}
