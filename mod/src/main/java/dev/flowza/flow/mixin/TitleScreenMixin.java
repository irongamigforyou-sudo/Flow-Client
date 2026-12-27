package dev.flowza.flow.mixin;

import dev.flowza.flow.FlowClient;
import dev.flowza.flow.ui.FlowTitle;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TitleScreen.class)
abstract class TitleScreenMixin extends Screen {
	@Unique
	private boolean flow$active;

	private TitleScreenMixin(Component title) {
		super(title);
	}

	@Inject(method = "init", at = @At("HEAD"), cancellable = true)
	private void flow$init(CallbackInfo ci) {
		flow$active = FlowClient.CONFIG.flowTitleScreen && !minecraft.isDemo();
		if (flow$active) {
			for (AbstractWidget widget : FlowTitle.widgets(minecraft, this, width, height)) {
				addRenderableWidget(widget);
			}
			ci.cancel();
		}
	}

	@Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
	private void flow$draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a, CallbackInfo ci) {
		if (flow$active) {
			FlowTitle.draw(graphics, width, height, mouseX, mouseY);
			super.extractRenderState(graphics, mouseX, mouseY, a);
			ci.cancel();
		}
	}
}