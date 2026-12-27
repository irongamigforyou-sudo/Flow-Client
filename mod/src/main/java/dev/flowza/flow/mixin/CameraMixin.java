package dev.flowza.flow.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.flowza.flow.world.Vision;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Camera.class)
abstract class CameraMixin {
	@ModifyReturnValue(method = "calculateFov", at = @At("RETURN"))
	private float flow$zoom(float fov) {
		return ((Camera) (Object) this).isPanoramicMode() ? fov : Vision.fov(fov);
	}

	@WrapOperation(method = "alignWithEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;setRotation(FF)V"))
	private void flow$freelook(Camera self, float yRot, float xRot, Operation<Void> original) {
		if (Vision.looking() && self.entity() == Minecraft.getInstance().player) {
			original.call(self, Vision.yaw(), Vision.pitch());
		} else {
			original.call(self, yRot, xRot);
		}
	}
}
