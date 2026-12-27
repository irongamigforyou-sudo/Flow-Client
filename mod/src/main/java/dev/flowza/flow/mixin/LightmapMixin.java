package dev.flowza.flow.mixin;

import dev.flowza.flow.FlowClient;
import net.minecraft.client.renderer.LightmapRenderStateExtractor;
import net.minecraft.client.renderer.state.LightmapRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LightmapRenderStateExtractor.class)
abstract class LightmapMixin {
	@Inject(method = "extract", at = @At("TAIL"))
	private void flow$bright(LightmapRenderState state, float partialTicks, CallbackInfo ci) {
		if (FlowClient.CONFIG.fullbright) {
			state.brightness = 1;
			state.nightVisionEffectIntensity = 1;
			state.darknessEffectScale = 0;
		}
	}
}
