package dev.flowza.flow.ui;

import dev.flowza.flow.FlowClient;
import dev.flowza.flow.FlowConfig;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphicsExtractor;

final class VisionPage extends Page {
	VisionPage() {
		super("Vision", Icon.EYE);
	}

	private static String key(KeyMapping key) {
		return key.getTranslatedKeyMessage().getString();
	}

	@Override
	public int draw(FlowScreen s, GuiGraphicsExtractor g, int x, int y, int w) {
		FlowConfig c = FlowClient.CONFIG;
		y = s.toggle(g, x, y, w, "Zoom", "Hold " + key(FlowClient.zoomKey) + ", and scroll to go closer", () -> c.zoom, () -> c.zoom = !c.zoom);
		y = s.slider(g, x, y, w, "Zoom strength", (c.zoomPower - 2) / 10, String.format("%.0fx", c.zoomPower), v -> c.zoomPower = Math.round(2 + v * 10));
		y = s.toggle(g, x, y, w, "Freelook", "Hold " + key(FlowClient.freelookKey) + " to look around without turning", () -> c.freelook, () -> c.freelook = !c.freelook);
		y = s.toggle(g, x, y, w, "Fullbright", "Press " + key(FlowClient.brightKey) + " to see in the dark", () -> c.fullbright, () -> c.fullbright = !c.fullbright);
		return s.note(g, x, y + 2, w, "Some servers don't allow freelook or fullbright. Check a server's rules and switch them off here if you need to. The keys can be changed in Options, Controls.");
	}
}
