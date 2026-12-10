package smp.carpet428.mixin.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import smp.carpet428.client.GuiScale428;
import smp.carpet428.client.Menu428Screen;

/** En 26.x la pantalla abierta vive en {@link Gui}: escala fija del mod y vuelta al menú 428 con Esc. */
@Mixin(Gui.class)
public abstract class GuiScreenMixin {
    @Shadow @Final private Minecraft minecraft;
    @Shadow private Screen screen;

    /** Esc en una pantalla del mod abierta desde el menú 428 vuelve al menú en vez de cerrar. */
    @Inject(method = "setScreen", at = @At("HEAD"), cancellable = true)
    private void carpet428$backToMenu(@Nullable Screen next, CallbackInfo ci) {
        Screen target = Menu428Screen.redirect(this.screen, next);
        if (target == null) return;
        ci.cancel();
        ((Gui) (Object) this).setScreen(target);
    }

    @Inject(method = "setScreen", at = @At("HEAD"))
    private void carpet428$applyScaleForScreen(@Nullable Screen next, CallbackInfo ci) {
        if (!GuiScale428.isModScreen(next) && !GuiScale428.isModScreen(this.screen)) return;
        int target = GuiScale428.scaleFor(this.minecraft, next);
        if (target != this.minecraft.getWindow().getGuiScale()) {
            this.minecraft.getWindow().setGuiScale(target);
        }
    }
}
