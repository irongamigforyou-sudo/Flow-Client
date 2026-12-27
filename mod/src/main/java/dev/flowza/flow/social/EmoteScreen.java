package dev.flowza.flow.social;

import dev.flowza.flow.FlowClient;
import dev.flowza.flow.cosmetics.Person;
import dev.flowza.flow.ui.Draw;
import dev.flowza.flow.ui.FlowScreen;
import dev.flowza.flow.ui.Theme;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;

/** The emote wheel, with you doing every emote on it. Hold the key, move toward one and let go, or click it. */
public final class EmoteScreen extends FlowScreen {
	/** Screens are wide, and the tiles need the room. */
	private static final float WIDER = 1.24f;
	private final Emotes.Emote[] all = Emotes.Emote.values();
	private final float[] size = new float[all.length];
	private int aimed = -1;

	public EmoteScreen() {
		super("Emotes", null);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float a) {
		g.fill(0, 0, width, height, 0x99070A10);
	}

	@Override
	protected void draw(GuiGraphicsExtractor g) {
		int cx = width / 2;
		int cy = height / 2;
		// Every emote has a tile with you doing it, all around a bigger one of the emote you point at.
		int w = Math.clamp(Math.round(height * 0.15f), 30, 72);
		boolean named = w >= 50;
		int h = named ? w + 8 : w + 3;
		float ry = (height - h) / 2f - 8;
		float rx = Math.min(ry * WIDER, (width - w) / 2f - 8);
		int half = Math.round(ry * 0.44f);
		double dx = (mouseX - cx) * ry / rx;
		double dy = mouseY - cy;
		aimed = Math.hypot(dx, dy) < ry * 0.42 ? -1 : Math.floorMod((int) Math.round(Math.atan2(dx, -dy) / (Math.PI * 2) * all.length), all.length);
		for (int i = 0; i < all.length; i++) {
			double angle = i * Math.PI * 2 / all.length;
			size[i] += ((i == aimed ? 1 : 0) - size[i]) * 0.3f;
			int x = Math.round(cx + (float) Math.sin(angle) * rx) - w / 2;
			int y = Math.round(cy - (float) Math.cos(angle) * ry) - h / 2;
			g.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xFF000000);
			int face = Draw.mix(t.raised(), t.accent(), size[i]);
			Draw.button(g, x, y, w, h, face, false);
			int floor = named ? y + h - 13 : y + h - 2;
			Person.small(g, all[i], x + 1, y + 2, x + w - 1, floor, (floor - y) * 0.33f);
			if (named) {
				Draw.center(g, Draw.fit(all[i].title, w - 4), x + w / 2, y + h - 12, Theme.on(face));
			}
		}
		int top = cy - half - 8;
		int bottom = cy + half + 8;
		g.fill(cx - half - 1, top - 1, cx + half + 1, bottom + 1, 0xFF000000);
		g.fill(cx - half, top, cx + half, bottom, t.raised());
		if (aimed < 0) {
			Draw.center(g, Draw.fit("Pick an emote", half * 2 - 8), cx, cy - 4, t.muted());
		} else {
			Person.emote(g, all[aimed], cx - half + 1, top + 2, cx + half - 1, bottom - 18, half * 0.64f);
			Draw.center(g, all[aimed].title, cx, bottom - 15, Theme.on(t.raised()));
		}
		spot(0, 0, width, height, this::choose);
	}
	private void choose() {
		onClose();
		if (aimed >= 0) {
			Emotes.play(all[aimed]);
		}
	}

	@Override
	public boolean keyReleased(KeyEvent event) {
		if (FlowClient.emoteKey.matches(event) && aimed >= 0) {
			choose();
			return true;
		}
		return super.keyReleased(event);
	}
}
