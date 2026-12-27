package dev.flowza.flow.ui;

import dev.flowza.flow.cosmetics.Cosmetic;
import java.util.Collection;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;

/** Small pictures of cosmetics to pick from. */
final class Shelf {
	private static final int SIZE = 40;

	private Shelf() {
	}

	static void icon(GuiGraphicsExtractor g, Cosmetic c, int x, int y, int size) {
		g.blit(RenderPipelines.GUI_TEXTURED, c.icon(), x, y, 0, 0, size, size, 96, 96, 96, 96);
	}

	/** Returns where the shelf ends. */
	static int draw(FlowScreen s, GuiGraphicsExtractor g, int x, int y, int w, Collection<Cosmetic> all, Predicate<Cosmetic> on, Consumer<Cosmetic> pick) {
		int across = Math.max(1, (w + 7) / (SIZE + 7));
		int i = 0;
		for (Cosmetic c : all) {
			int cx = x + i % across * (SIZE + 7);
			int cy = y + i / across * (SIZE + 7);
			i++;
			float warm = s.warm(cx, cy, SIZE, SIZE);
			boolean lit = on.test(c);
			Draw.round(g, cx, cy, SIZE, SIZE, 7, lit ? s.t.accent() : Draw.mix(s.t.raised(), s.t.key(), warm));
			icon(g, c, cx + 5, cy + 5, 30);
			s.spot(cx, cy, SIZE, SIZE, () -> pick.accept(c));
		}
		return y + (i + across - 1) / across * (SIZE + 7) + 3;
	}
}
