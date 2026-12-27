package dev.flowza.flow.ui;

import dev.flowza.flow.FlowClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

final class BoostPage extends Page {
	private static final int[] GOALS = {60, 144, 240, 360, 500};

	BoostPage() {
		super("Boost", Icon.BOLT);
	}

	@Override
	public int draw(FlowScreen s, GuiGraphicsExtractor g, int x, int y, int w) {
		Minecraft mc = Minecraft.getInstance();
		Draw.round(g, x, y, w, 92, 9, s.t.raised());
		Draw.block(g, x + 32, y + 32, 42, s.t.accent());
		Draw.icon(g, Icon.BOLT, x + 32, y + 32, 26, s.t.onAccent());
		Draw.big(g, mc.getFps() + " fps", x + 62, y + 13, 1.9f, s.t.text());
		Draw.text(g, Draw.fit(Boost.result().isEmpty() ? "Finds your best settings." : Boost.result(), w - 70), x + 62, y + 36, s.t.muted());
		if (mc.level == null) {
			Draw.center(g, "Join a world first, then press Boost there.", x + w / 2, y + 70, s.t.muted());
		} else {
			s.button(g, x + 8, y + 62, w - 16, 22, Icon.BOLT, "Boost my FPS", FlowScreen.Kind.ACCENT, () -> {
				mc.gui.setScreen(null);
				Boost.start();
			});
		}
		y += 102;
		int goal = 0;
		String[] names = new String[GOALS.length];
		for (int i = 0; i < GOALS.length; i++) {
			names[i] = GOALS[i] + "";
			goal = GOALS[i] == FlowClient.CONFIG.boostGoal ? i : goal;
		}
		y = s.choice(g, x, y, w, "FPS I want", names, goal, i -> FlowClient.CONFIG.boostGoal = GOALS[i]);
		y = s.heading(g, x, y + 2, "Or pick one yourself");
		int each = (w - 16) / 3;
		int i = 0;
		for (Performance.Level level : Performance.LEVELS) {
			s.button(g, x + i % 3 * (each + 8), y, each, 20, level.name(), FlowScreen.Kind.QUIET, () -> Performance.apply(level));
			y += i++ % 3 == 2 ? 28 : 0;
		}
		if (FlowClient.CONFIG.beforePreset != null) {
			s.button(g, x + 2 * (each + 8), y, each, 20, Icon.REPLAY, "Undo", FlowScreen.Kind.GHOST, Performance::undo);
		}
		return y + 24;
	}
}
