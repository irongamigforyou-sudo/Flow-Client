package dev.flowza.flow.mixin;

import dev.flowza.flow.FlowClient;
import dev.flowza.flow.ui.SideTab;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PauseScreen.class)
abstract class PauseScreenMixin extends Screen {
	private PauseScreenMixin(Component title) {
		super(title);
	}

	@Inject(method = "createPauseMenu", at = @At("TAIL"))
	private void flow$tabs(CallbackInfo ci) {
		if (FlowClient.CONFIG.pauseTabs) {
			SideTab.all(minecraft, this, width, height).forEach(this::addRenderableWidget);
		}
	}
}
