package smp.carpet428.mixin.client;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import smp.carpet428.client.DockOverlay428;
import smp.carpet428.client.GuiScale428;
import smp.carpet428.client.MaterialsHudOverlay;
import smp.carpet428.client.PerimeterHudOverlay;

@Mixin(Hud.class)
public class InGameHudMixin {
	@Inject(method = "extractRenderState", at = @At("TAIL"))
	private void carpet428$renderMaterialsHud(GuiGraphicsExtractor context, DeltaTracker tickCounter, CallbackInfo ci) {
		float k = GuiScale428.hudFactor(Minecraft.getInstance());
		context.pose().pushMatrix();
		context.pose().scale(k, k);
		try {
			MaterialsHudOverlay.render(context);
			PerimeterHudOverlay.render(context);
			DockOverlay428.render(context, tickCounter.getGameTimeDeltaTicks());
		} finally {
			context.pose().popMatrix();
		}
	}
}
