package smp.carpet428.mixin.client;

import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import com.mojang.blaze3d.platform.InputConstants;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import smp.carpet428.client.DockOverlay428;
import smp.carpet428.client.Menu428Screen;
import smp.carpet428.client.ScreenKeybinds;

/** Teclas del dock: Esc cierra el dock fijado y la tecla que lo abrió no se cuela en la pantalla elegida. */
@Mixin(KeyboardHandler.class)
public abstract class KeyboardMixin {
    @Shadow @Final private Minecraft minecraft;

    /** Marca la pulsación de Esc para que el menú 428 sepa que hay que volver atrás. */
    @Inject(method = "keyPress", at = @At("HEAD"))
    private void carpet428$markEsc(long window, int action, KeyEvent event, CallbackInfo ci) {
        int key = event.key();
        if (key == InputConstants.KEY_ESCAPE && action == InputConstants.PRESS) Menu428Screen.beginEsc();
        else Menu428Screen.endEsc();
    }

    @Inject(method = "keyPress", at = @At("RETURN"))
    private void carpet428$unmarkEsc(long window, int action, KeyEvent event, CallbackInfo ci) {
        int key = event.key();
        Menu428Screen.endEsc();
    }

    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void carpet428$closePinnedDock(long window, int action, KeyEvent event, CallbackInfo ci) {
        int key = event.key();
        if (key != InputConstants.KEY_ESCAPE || this.minecraft.gui.screen() != null || !DockOverlay428.isPinned()) return;
        if (window != this.minecraft.getWindow().handle()) return;
        if (action == InputConstants.PRESS) DockOverlay428.closePinned(this.minecraft);
        ci.cancel();
    }

    /** Con el dock abierto, 1-9 y 0 abren el apartado con ese número en vez de cambiar de slot. */
    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void carpet428$dockHotkeys(long window, int action, KeyEvent event, CallbackInfo ci) {
        int key = event.key();
        if (key < InputConstants.KEY_0 || key > InputConstants.KEY_9 || action == InputConstants.RELEASE) return;
        if (window != this.minecraft.getWindow().handle() || this.minecraft.gui.screen() != null || !DockOverlay428.isVisible()) return;
        if (action == InputConstants.PRESS) DockOverlay428.handleHotkey(this.minecraft, key - InputConstants.KEY_0);
        ci.cancel();
    }

    /**
     * Si se abrió una pantalla desde el dock con su tecla (Tab) aún pulsada, esa tecla no llega a la pantalla
     * (si no, la autorrepetición va saltando entre botones). Vuelve a contar al soltarlo y pulsarlo otra vez.
     */
    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void carpet428$ignoreHeldDockKey(long window, int action, KeyEvent event, CallbackInfo ci) {
        int key = event.key();
        if (!DockOverlay428.ignoringHeldKey() || window != this.minecraft.getWindow().handle()) return;
        if (!ScreenKeybinds.dockKey().matches(event)) return;
        if (action == InputConstants.RELEASE) {
            DockOverlay428.releaseHeldKey();
            return;
        }
        if (this.minecraft.gui.screen() != null) ci.cancel();
    }
}
