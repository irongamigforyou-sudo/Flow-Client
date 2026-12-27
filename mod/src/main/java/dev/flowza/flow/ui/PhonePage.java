package dev.flowza.flow.ui;

import dev.flowza.flow.FlowClient;
import dev.flowza.flow.FlowConfig;
import dev.flowza.flow.phone.PhoneScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

final class PhonePage extends Page {
	PhonePage() {
		super("Phone", Icon.PHONE);
	}

	@Override
	public int draw(FlowScreen s, GuiGraphicsExtractor g, int x, int y, int w) {
		FlowConfig c = FlowClient.CONFIG;
		s.button(g, x, y, w, 24, Icon.PHONE, "Open the phone", FlowScreen.Kind.ACCENT, () -> Minecraft.getInstance().gui.setScreen(new PhoneScreen(s)));
		y += 34;
		y = s.slider(g, x, y, w, "Call volume", c.callVolume / 2, Math.round(c.callVolume * 100) + "%", v -> c.callVolume = (float) v * 2);
		y = s.slider(g, x, y, w, "Mic cutoff", c.micGate / 0.1, c.micGate == 0 ? "always on" : Math.round(c.micGate * 1000) + "", v -> c.micGate = (float) v * 0.1f);
		y = s.toggle(g, x, y, w, "Do not disturb", () -> c.doNotDisturb, () -> c.doNotDisturb = !c.doNotDisturb);
		y = s.toggle(g, x, y, w, "Show friends which server I'm on", "They can join you with one click", () -> c.shareServer, () -> {
			c.shareServer = !c.shareServer;
			FlowClient.phone().sendStatus();
		});
		y = s.slider(g, x, y, w, "Shared view sharpness", (c.videoWidth - 160) / 320.0, c.videoWidth + " wide", v -> c.videoWidth = 160 + (int) Math.round(v * 4) * 80);
		return s.slider(g, x, y, w, "Shared view smoothness", (c.videoFps - 5) / 19.0, c.videoFps + " fps", v -> c.videoFps = 5 + (int) Math.round(v * 19));
	}
}
