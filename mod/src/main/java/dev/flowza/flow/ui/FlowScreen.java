package dev.flowza.flow.ui;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleConsumer;
import java.util.function.IntConsumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;

/**
 * A screen that is drawn from scratch every frame. Drawing something clickable also registers what a click on it
 * does, so what you see and what you can press never disagree.
 */
public abstract class FlowScreen extends Screen {
	public enum Kind {
		ACCENT, QUIET, GHOST, DANGER
	}

	private record Spot(int x, int y, int w, int h, DoubleConsumer action, boolean drag, Field field) {
		boolean has(double mx, double my) {
			return mx >= x && my >= y && mx < x + w && my < y + h;
		}
	}

	/** The space between two things on a page. */
	public static final int GAP = 8;

	final Screen parent;
	protected int mouseX;
	protected int mouseY;
	public Theme t = Theme.get();
	protected Field typing;
	private final List<Spot> spots = new ArrayList<>();
	private final Map<Long, Float> warmth = new HashMap<>();
	private Spot held;
	private long last = Util.getMillis();
	private float step;
	private double scroll;
	private double scrollTo;
	private int hidden;
	private int[] clip;

	protected FlowScreen(String title, Screen parent) {
		super(Component.literal(title));
		this.parent = parent;
	}

	/** Draws everything. Called once per frame after the background. */
	protected abstract void draw(GuiGraphicsExtractor g);

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float a) {
		Backdrop.behindMenu(g, width, height, mx, my);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float a) {
		mouseX = mx;
		mouseY = my;
		t = Theme.get();
		long now = Util.getMillis();
		step = Math.min(0.1f, (now - last) / 1000f);
		last = now;
		spots.clear();
		clip = null;
		Field.listen(this, typing != null);
		draw(g);
	}

	// ---- where things are ----

	public boolean over(int x, int y, int w, int h) {
		return mouseX >= x && mouseY >= y && mouseX < x + w && mouseY < y + h && (clip == null || mouseY >= clip[1] && mouseY < clip[1] + clip[3]);
	}

	private void add(int x, int y, int w, int h, DoubleConsumer action, boolean drag, Field field) {
		if (clip != null) {
			int top = Math.max(y, clip[1]);
			int bottom = Math.min(y + h, clip[1] + clip[3]);
			y = top;
			h = bottom - top;
		}
		if (h > 0) {
			spots.add(new Spot(x, y, w, h, action, drag, field));
		}
	}

	/** Makes an area do something when it is clicked. */
	public void spot(int x, int y, int w, int h, Runnable action) {
		add(x, y, w, h, v -> action.run(), false, null);
	}

	/** An area that is dragged across. It gets how far along the pointer is, from 0 to 1. */
	public void drag(int x, int y, int w, int h, DoubleConsumer action) {
		add(x, y, w, h, action, true, null);
	}

	private static long at(int x, int y) {
		return (long) x << 32 | y & 0xFFFFFFFFL;
	}

	/** Fades from 0 to 1 while the pointer rests on something, and back when it leaves. */
	public float warm(int x, int y, int w, int h) {
		float now = warmth.getOrDefault(at(x, y), 0f);
		now += ((over(x, y, w, h) ? 1 : 0) - now) * Math.min(1, step * 16);
		if (now < 0.01f) {
			warmth.remove(at(x, y));
			return 0;
		}
		warmth.put(at(x, y), now);
		return now;
	}

	// ---- scrolling ----

	public void beginScroll(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		clip = new int[] {x, y, w, h};
		scroll += (scrollTo - scroll) * Math.min(1, step * 18);
		if (Math.abs(scrollTo - scroll) < 0.5) {
			scroll = scrollTo;
		}
		g.enableScissor(x, y, x + w, y + h);
	}

	public int scrolled() {
		return (int) Math.round(scroll);
	}

	public void endScroll(GuiGraphicsExtractor g, int contentHeight) {
		g.disableScissor();
		int x = clip[0] + clip[2] + 6;
		int y = clip[1] + 4;
		int h = clip[3] - 8;
		hidden = Math.max(0, contentHeight - clip[3]);
		clip = null;
		scrollTo = Math.clamp(scrollTo, 0, hidden);
		if (hidden > 0) {
			int bar = Math.max(16, h * h / (hidden + h));
			Draw.round(g, x, y + (int) ((h - bar) * Math.min(1, scroll / hidden)), 3, bar, 1, t.key());
		}
	}

	public void toTop() {
		scroll = 0;
		scrollTo = 0;
	}

	// ---- things to press ----

	public void button(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, Kind kind, Runnable action) {
		button(g, x, y, w, h, null, label, kind, action);
	}

	/** A button with an icon, a label or both. */
	public void button(GuiGraphicsExtractor g, int x, int y, int w, int h, Icon icon, String label, Kind kind, Runnable action) {
		float warm = warm(x, y, w, h);
		int face = switch (kind) {
			case ACCENT -> t.accent();
			case DANGER -> 0xFFE5484D;
			case QUIET -> t.key();
			case GHOST -> Draw.alpha(t.key(), warm);
		};
		int ink = kind == Kind.GHOST ? Draw.mix(t.muted(), t.text(), warm) : Theme.on(face);
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		if (kind == Kind.GHOST) {
			g.fill(0, 0, w, h, face);
		} else {
			Draw.button(g, 0, 0, w, h, Draw.hot(face, warm), false);
		}
		if (label.isEmpty()) {
			Draw.icon(g, icon, w / 2f, h / 2f, Math.min(13, h - 4), ink);
		} else {
			int room = w - 8 - (icon == null ? 0 : 14);
			String shown = Draw.fit(label, room);
			int left = (w - Draw.width(shown) - (icon == null ? 0 : 14)) / 2;
			if (icon != null) {
				Draw.icon(g, icon, left + 5, h / 2f, 11, ink);
				left += 14;
			}
			Draw.text(g, shown, left, (h - 8) / 2, ink);
		}
		g.pose().popMatrix();
		spot(x, y, w, h, action);
	}

	public void field(GuiGraphicsExtractor g, Field field, int x, int y, int w, int h, String hint) {
		field.draw(g, t, x, y, w, h, hint, typing == field);
		add(x, y, w, h, v -> typing = field, false, field);
	}

	// ---- rows of a page ----

	public int heading(GuiGraphicsExtractor g, int x, int y, String text) {
		Draw.text(g, text, x, y + 8, t.text());
		return y + 25;
	}

	public int note(GuiGraphicsExtractor g, int x, int y, int w, String text) {
		return Draw.wrap(g, text, x, y + 2, w, t.muted()) + 9;
	}

	public int toggle(GuiGraphicsExtractor g, int x, int y, int w, String label, BooleanSupplier on, Runnable flip) {
		return toggle(g, x, y, w, label, "", on, flip);
	}

	public int toggle(GuiGraphicsExtractor g, int x, int y, int w, String label, String about, BooleanSupplier on, Runnable flip) {
		int h = about.isEmpty() ? 23 : 34;
		Draw.round(g, x, y, w, h, 7, Draw.hot(t.raised(), warm(x, y, w, h)));
		Draw.text(g, Draw.fit(label, w - 60), x + 10, about.isEmpty() ? y + 8 : y + 7, t.text());
		if (!about.isEmpty()) {
			Draw.text(g, Draw.fit(about, w - 60), x + 10, y + 19, t.muted());
		}
		toggleSwitch(g, x + w - 36, y + h / 2 - 7, on.getAsBoolean());
		spot(x, y, w, h, flip);
		return y + h + GAP;
	}

	private void toggleSwitch(GuiGraphicsExtractor g, int x, int y, boolean on) {
		long key = at(x, y) ^ Long.MIN_VALUE;
		float now = warmth.getOrDefault(key, on ? 1f : 0f);
		now += ((on ? 1 : 0) - now) * Math.min(1, step * 16);
		warmth.put(key, now);
		g.fill(x, y + 1, x + 26, y + 13, Draw.mix(t.key(), Theme.ON, now));
		int knob = x + 1 + Math.round(14 * now);
		Draw.button(g, knob, y + 2, 10, 10, 0xFFE9ECF1, false);
	}

	/** A slider for a value between 0 and 1. */
	public int slider(GuiGraphicsExtractor g, int x, int y, int w, String label, double value, String shown, DoubleConsumer set) {
		value = Math.clamp(value, 0, 1);
		Draw.round(g, x, y, w, 23, 7, t.raised());
		int name = w * 42 / 100;
		Draw.text(g, Draw.fit(label, name - 14), x + 10, y + 8, t.text());
		int bar = w - name - 58;
		int left = x + name;
		Draw.round(g, left, y + 10, bar, 4, 2, t.deep());
		Draw.round(g, left, y + 10, Math.max(4, (int) (bar * value)), 4, 2, t.accent());
		Draw.button(g, left + (int) (bar * value) - 3, y + 6, 6, 12, Draw.mix(0xFFD5D9E2, 0xFFFFFFFF, warm(left - 4, y, bar + 8, 23)), false);
		Draw.text(g, shown, x + w - 10 - Draw.width(shown), y + 8, t.muted());
		drag(left, y + 2, bar, 19, set);
		return y + 23 + GAP;
	}

	/** A row of choices of which one is on. */
	public int choice(GuiGraphicsExtractor g, int x, int y, int w, String label, String[] options, int chosen, IntConsumer set) {
		Draw.round(g, x, y, w, 23, 7, t.raised());
		int name = label.isEmpty() ? 4 : w * 32 / 100;
		if (!label.isEmpty()) {
			Draw.text(g, Draw.fit(label, name - 14), x + 10, y + 8, t.text());
		}
		int room = w - name - 4;
		int each = room / options.length;
		for (int i = 0; i < options.length; i++) {
			int index = i;
			int at = x + name + i * each;
			float warm = warm(at, y + 3, each - 3, 17);
			boolean on = i == chosen;
			Draw.round(g, at, y + 3, each - 3, 17, 5, on ? t.accent() : Draw.alpha(t.key(), 0.35f + 0.65f * warm));
			Draw.center(g, Draw.fit(options[i], each - 7), at + (each - 3) / 2, y + 8, on ? t.onAccent() : Draw.mix(t.muted(), t.text(), warm));
			spot(at, y + 3, each - 3, 17, () -> set.accept(index));
		}
		return y + 23 + GAP;
	}

	// ---- input ----

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		typing = null;
		for (int i = spots.size() - 1; i >= 0; i--) {
			Spot s = spots.get(i);
			if (s.has(event.x(), event.y())) {
				held = s.drag ? s : null;
				s.action.accept(Math.clamp((event.x() - s.x) / s.w, 0, 1));
				return true;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (held != null) {
			held.action.accept(Math.clamp((event.x() - held.x) / held.w, 0, 1));
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		held = null;
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		scrollTo = Math.clamp(scrollTo - scrollY * 32, 0, hidden);
		return true;
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		return typing != null ? typing.typed(event) : super.charTyped(event);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		return typing != null && typing.key(event) || super.keyPressed(event);
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(parent);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
