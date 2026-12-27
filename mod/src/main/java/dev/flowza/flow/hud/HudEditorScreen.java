package dev.flowza.flow.hud;

import dev.flowza.flow.FlowClient;
import dev.flowza.flow.FlowConfig;
import dev.flowza.flow.ui.Draw;
import dev.flowza.flow.ui.FlowScreen;
import dev.flowza.flow.ui.Icon;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;

/** Drag pieces to where you want them. They snap to the edges, the middle and each other. */
public final class HudEditorScreen extends FlowScreen {
	private static final int SNAP = 4;
	private static final int[] COLORS = {0, 0xFFFFFF, 0xFF5C5C, 0xFF9F45, 0xFFD84A, 0x55DD7A, 0x4FD8E8, 0x5B8CFF, 0xB07CFF, 0xFF7CC4};

	private FlowHud.Piece picked;
	private FlowHud.Piece held;
	private boolean sizing;
	private boolean adding;
	private double grabX;
	private double grabY;
	private int guideX = -1;
	private int guideY = -1;
	private int[] panel = {0, 0, 0, 0};

	public HudEditorScreen(Screen parent) {
		super("HUD editor", parent);
	}

	/** Opens with this piece picked, switched on so there is something to see. */
	public HudEditorScreen(Screen parent, FlowHud.Piece piece) {
		this(parent);
		picked = piece;
		piece.settings().on = true;
	}

	private int w(FlowHud.Piece p) {
		return Math.round(p.width(minecraft) * p.settings().scale);
	}

	private int h(FlowHud.Piece p) {
		return Math.round(p.height(minecraft) * p.settings().scale);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float a) {
		if (minecraft.level == null) {
			super.extractBackground(g, mx, my, a);
		} else {
			g.fill(0, 0, width, height, 0x44070A10);
		}
	}

	@Override
	protected void draw(GuiGraphicsExtractor g) {
		for (int x = 0; x < width; x += 20) {
			g.fill(x, 0, x + 1, height, 0x0CFFFFFF);
		}
		for (int y = 0; y < height; y += 20) {
			g.fill(0, y, width, y + 1, 0x0CFFFFFF);
		}
		FlowHud.Piece hovered = held != null ? held : adding ? null : at(mouseX, mouseY);
		for (FlowHud.Piece p : FlowHud.PIECES) {
			if (!p.settings().on) {
				continue;
			}
			int x = p.x(minecraft);
			int y = p.y(minecraft);
			boolean strong = p == hovered || p == picked;
			g.outline(x - 2, y - 2, w(p) + 4, h(p) + 4, strong ? t.accent() : 0x40FFFFFF);
			FlowHud.draw(g, minecraft, p);
			if (strong) {
				Draw.block(g, x + w(p) + 2, y + h(p) + 2, 8, t.accent());
			}
		}
		if (guideX >= 0) {
			g.fill(guideX, 0, guideX + 1, height, t.accent());
		}
		if (guideY >= 0) {
			g.fill(0, guideY, width, guideY + 1, t.accent());
		}
		g.nextStratum();
		bar(g);
		if (adding) {
			pieces(g);
		} else if (picked != null && held == null) {
			options(g);
		} else {
			panel = new int[] {0, 0, 0, 0};
		}
	}

	private void bar(GuiGraphicsExtractor g) {
		int x = width / 2 - 112;
		int y = height - 38;
		Draw.panel(g, x, y, 224, 32, t.deep(), t.key());
		button(g, x + 6, y + 6, 72, 20, Icon.PLUS, "Pieces", adding ? Kind.ACCENT : Kind.QUIET, () -> {
			adding = !adding;
			picked = null;
		});
		button(g, x + 86, y + 6, 60, 20, Icon.REPLAY, "Reset", Kind.GHOST, () -> {
			FlowHud.reset();
			picked = null;
		});
		button(g, x + 158, y + 6, 60, 20, Icon.CHECK, "Done", Kind.ACCENT, this::onClose);
	}

	/** Every piece, to switch on and off. */
	private void pieces(GuiGraphicsExtractor g) {
		int w = Math.min(340, width - 20);
		int rows = (FlowHud.PIECES.size() + 2) / 3;
		int h = rows * 24 + 13;
		int x = (width - w) / 2;
		int y = height - 44 - h;
		panel = new int[] {x, y, w, h};
		Draw.panel(g, x, y, w, h, t.deep(), t.key());
		int each = (w - 16) / 3;
		int i = 0;
		for (FlowHud.Piece p : FlowHud.PIECES) {
			int px = x + 8 + i % 3 * each;
			int py = y + 8 + i / 3 * 24;
			i++;
			button(g, px, py, each - 6, 18, p.settings().on ? Icon.CHECK : null, p.name, p.settings().on ? Kind.ACCENT : Kind.QUIET, () -> p.settings().on = !p.settings().on);
		}
	}

	/** What can be changed about the picked piece, next to it. */
	private void options(GuiGraphicsExtractor g) {
		FlowConfig.Hud s = picked.settings();
		int w = 176;
		int h = 136;
		int x = picked.x(minecraft) + w(picked) + 10;
		if (x + w > width - 4) {
			x = picked.x(minecraft) - w - 10;
		}
		x = Math.clamp(x, 4, Math.max(4, width - w - 4));
		int y = Math.clamp(picked.y(minecraft), 4, Math.max(4, height - h - 44));
		panel = new int[] {x, y, w, h};
		Draw.panel(g, x, y, w, h, t.deep(), t.key());
		Draw.big(g, picked.name, x + 10, y + 8, 1.1f, t.text());
		button(g, x + w - 24, y + 5, 18, 16, Icon.TRASH, "", Kind.GHOST, () -> {
			s.on = false;
			picked = null;
		});
		int row = slider(g, x + 6, y + 27, w - 12, "Size", (s.scale - 0.5) / 2.5, String.format("%.1fx", s.scale), v -> s.scale = Math.round((0.5 + v * 2.5) * 10) / 10f);
		row = slider(g, x + 6, row, w - 12, "Background", s.see, Math.round(s.see * 100) + "%", v -> s.see = (float) v);
		Draw.text(g, "Color", x + 10, row + 4, t.muted());
		int each = (w - 20) / COLORS.length;
		for (int i = 0; i < COLORS.length; i++) {
			int color = COLORS[i];
			int cx = x + 10 + i * each + each / 2;
			boolean on = s.color == color;
			Draw.block(g, cx, row + 26, on ? 15 : 12, on ? t.text() : t.key());
			Draw.block(g, cx, row + 26, 10, color == 0 ? t.text() : 0xFF000000 | color);
			spot(cx - each / 2, row + 17, each, 18, () -> s.color = color);
		}
	}

	private FlowHud.Piece at(double x, double y) {
		for (FlowHud.Piece p : FlowHud.PIECES.reversed()) {
			int px = p.x(minecraft);
			int py = p.y(minecraft);
			if (p.settings().on && x >= px - 2 && y >= py - 2 && x < px + w(p) + 6 && y < py + h(p) + 6) {
				return p;
			}
		}
		return null;
	}

	private boolean onControls(double x, double y) {
		return x >= panel[0] && y >= panel[1] && x < panel[0] + panel[2] && y < panel[1] + panel[3]
			|| y > height - 38 && Math.abs(x - width / 2.0) < 112;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (onControls(event.x(), event.y())) {
			return super.mouseClicked(event, doubleClick);
		}
		adding = false;
		FlowHud.Piece p = at(event.x(), event.y());
		picked = p;
		if (p != null) {
			int right = p.x(minecraft) + w(p);
			int bottom = p.y(minecraft) + h(p);
			sizing = event.x() > right - 3 && event.y() > bottom - 3;
			held = p;
			grabX = event.x() - p.x(minecraft);
			grabY = event.y() - p.y(minecraft);
		}
		return true;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (held == null) {
			return super.mouseDragged(event, dx, dy);
		}
		FlowConfig.Hud s = held.settings();
		if (sizing) {
			int x = held.x(minecraft);
			int y = held.y(minecraft);
			s.scale = (float) Math.clamp((event.x() - x) / held.width(minecraft), 0.5, 3);
			put(held, x, y);
			return true;
		}
		double x = event.x() - grabX;
		double y = event.y() - grabY;
		guideX = -1;
		guideY = -1;
		if (!event.hasShiftDown()) {
			List<Integer> xs = new ArrayList<>(List.of(4, width / 2, width - 4));
			List<Integer> ys = new ArrayList<>(List.of(4, height / 2, height - 4));
			for (FlowHud.Piece p : FlowHud.PIECES) {
				if (p != held && p.settings().on) {
					xs.add(p.x(minecraft));
					xs.add(p.x(minecraft) + w(p));
					ys.add(p.y(minecraft));
					ys.add(p.y(minecraft) + h(p));
				}
			}
			double[] sx = snap(x, w(held), xs);
			double[] sy = snap(y, h(held), ys);
			x = sx[0];
			guideX = (int) sx[1];
			y = sy[0];
			guideY = (int) sy[1];
		}
		put(held, x, y);
		return true;
	}

	/** The nearest line that the start, middle or end of a piece can sit on. */
	private static double[] snap(double at, int size, List<Integer> lines) {
		double best = SNAP;
		double[] result = {at, -1};
		for (int line : lines) {
			for (double part : new double[] {0, size / 2.0, size}) {
				double off = Math.abs(at + part - line);
				if (off < best) {
					best = off;
					result = new double[] {line - part, line};
				}
			}
		}
		return result;
	}

	private void put(FlowHud.Piece p, double x, double y) {
		p.settings().x = share(x, width - p.width(minecraft) * p.settings().scale);
		p.settings().y = share(y, height - p.height(minecraft) * p.settings().scale);
	}

	private static float share(double value, double space) {
		return space <= 0 ? 0 : (float) Math.clamp(value / space, 0, 1);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		held = null;
		guideX = -1;
		guideY = -1;
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		FlowHud.Piece p = at(x, y);
		if (p != null) {
			p.settings().scale = Math.clamp(p.settings().scale + (float) scrollY * 0.1f, 0.5f, 3);
		}
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (picked != null && (event.isLeft() || event.isRight() || event.isUp() || event.isDown())) {
			put(picked, picked.x(minecraft) + (event.isRight() ? 1 : event.isLeft() ? -1 : 0), picked.y(minecraft) + (event.isDown() ? 1 : event.isUp() ? -1 : 0));
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public void onClose() {
		FlowClient.CONFIG.save();
		super.onClose();
	}
}
