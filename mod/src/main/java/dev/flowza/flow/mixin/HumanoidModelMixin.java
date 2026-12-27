package dev.flowza.flow.mixin;

import dev.flowza.flow.social.Emotes;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HumanoidModel.class)
abstract class HumanoidModelMixin {
	/** Armor and capes have models of their own that are posed here too, so they join in. */
	@Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at = @At("TAIL"))
	private void flow$emote(HumanoidRenderState state, CallbackInfo ci) {
		Emotes.Playing playing = state instanceof AvatarRenderState ? state.getData(Emotes.NOW) : null;
		if (playing != null) {
			Emotes.pose((HumanoidModel<?>) (Object) this, playing);
		}
	}
}
