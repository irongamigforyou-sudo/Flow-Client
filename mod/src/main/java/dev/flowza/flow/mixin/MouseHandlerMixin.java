package dev.flowza.flow.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.flowza.flow.world.Vision;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
abstract class MouseHandlerMixin {
	@WrapOperation(method = "turnPlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"))
	private void flow$turn(LocalPlayer player, double dx, double dy, Operation<Void> original) {
		double share = Vision.turned(dx, dy);
		if (share > 0) {
			original.call(player, dx * share, dy * share);
		}
	}

	@Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
	private void flow$scroll(long handle, double x, double y, CallbackInfo ci) {
		if (Minecraft.getInstance().gui.screen() == null && Vision.scrolled(y)) {
			ci.cancel();
		}
	}
}
