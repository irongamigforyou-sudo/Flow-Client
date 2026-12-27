package dev.flowza.flow.ui;

import dev.flowza.flow.FlowClient;
import dev.flowza.flow.FlowConfig;
import net.minecraft.client.gui.GuiGraphicsExtractor;

final class LookPage extends Page {
	LookPage() {
		super("Look", Icon.BRUSH);
	}

	@Override
	public int draw(FlowScreen s, GuiGraphicsExtractor g, int x, int y, int w) {
		FlowConfig c = FlowClient.CONFIG;
		int each = (w - 4 * 8) / 5;
		for (int i = 0; i < Theme.ALL.length; i++) {
			Theme option = Theme.ALL[i];
			int index = i;
			int tx = x + i * (each + 8);
			if (i == Math.floorMod(c.theme, Theme.ALL.length)) {
				Draw.frame(g, tx, y, each, 52, 8, s.t.accent());
			}
			Draw.round(g, tx, y, each, 52, 8, Draw.hot(option.deep(), s.warm(tx, y, each, 52)));
			Draw.round(g, tx + 7, y + 7, each - 14, 24, 5, option.panel());
			Draw.round(g, tx + 12, y + 12, each / 3, 3, 1, option.text());
			Draw.round(g, tx + 12, y + 19, each / 4, 6, 2, option.key());
			Draw.block(g, tx + each - 18, y + 19, 13, option.accent());
			Draw.center(g, option.name(), tx + each / 2, y + 37, option.text());
			s.spot(tx, y, each, 52, () -> {
				c.theme = index;
				c.customAccent = 0;
			});
		}
		y = s.heading(g, x, y + 62, "Your own accent color");
		for (int i = 0; i < w; i += 2) {
			g.fill(x + i, y, x + Math.min(w, i + 2), y + 12, 0xFF000000 | hue(i / (float) w));
		}
		s.drag(x, y, w, 12, v -> c.customAccent = hue((float) v));
		y += 23;
		y = s.toggle(g, x, y, w, "Flow title screen", () -> c.flowTitleScreen, () -> c.flowTitleScreen = !c.flowTitleScreen);
		return s.toggle(g, x, y, w, "Side tabs in the pause menu", () -> c.pauseTabs, () -> c.pauseTabs = !c.pauseTabs);
	}

	private static int hue(float h) {
		return java.awt.Color.HSBtoRGB(h, 0.7f, 1) & 0xFFFFFF;
	}
}
