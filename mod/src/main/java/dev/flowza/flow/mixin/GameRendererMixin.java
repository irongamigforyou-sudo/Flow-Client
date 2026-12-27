package dev.flowza.flow.mixin;

import dev.flowza.flow.FlowClient;
import dev.flowza.flow.ui.Boost;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
	/** The world is drawn but the HUD isn't yet, so chat and menus are never part of a shared camera picture. */
	@Inject(method = "render", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/GameRenderer;applyPostEffects()V", shift = At.Shift.AFTER))
	private void flow$worldDrawn(CallbackInfo ci) {
		Boost.frame();
		FlowClient.camera().worldDrawn(((GameRenderer) (Object) this).mainRenderTarget());
	}
}