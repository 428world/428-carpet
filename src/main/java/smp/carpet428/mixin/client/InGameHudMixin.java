package smp.carpet428.mixin.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.client.render.RenderTickCounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import smp.carpet428.client.DockOverlay428;
import smp.carpet428.client.GuiScale428;
import smp.carpet428.client.MaterialsHudOverlay;
import smp.carpet428.client.PerimeterHudOverlay;

@Mixin(InGameHud.class)
public class InGameHudMixin {
	@Inject(method = "render", at = @At("TAIL"))
	private void carpet428$renderMaterialsHud(DrawContext context, RenderTickCounter tickCounter, CallbackInfo ci) {
		float k = GuiScale428.hudFactor(MinecraftClient.getInstance());
		context.getMatrices().pushMatrix();
		context.getMatrices().scale(k, k);
		try {
			MaterialsHudOverlay.render(context);
			PerimeterHudOverlay.render(context);
			DockOverlay428.render(context, tickCounter.getDynamicDeltaTicks());
		} finally {
			context.getMatrices().popMatrix();
		}
	}
}
