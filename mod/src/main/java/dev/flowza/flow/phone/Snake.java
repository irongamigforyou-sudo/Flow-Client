package dev.flowza.flow.phone;

import com.mojang.blaze3d.platform.InputConstants;
import dev.flowza.flow.FlowClient;
import dev.flowza.flow.ui.Draw;
import dev.flowza.flow.ui.Theme;
import java.util.ArrayDeque;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** The game every phone needs. */
final class Snake {
	private static final int COLS = 13;
	private static final int ROWS = 17;

	private final ArrayDeque<Integer> body = new ArrayDeque<>();
	private int dir;
	private int turned;
	private int food;
	private boolean over = true;
	private boolean fresh = true;
	private int score;
	private int wait;

	private void restart() {
		body.clear();
		body.add(cell(4, 8));
		body.add(cell(5, 8));
		body.add(cell(6, 8));
		dir = 0;
		turned = 0;
		score = 0;
		over = false;
		fresh = false;
		placeFood();
	}

	private static int cell(int x, int y) {
		return y * COLS + x;
	}

	private void placeFood() {
		do {
			food = ThreadLocalRandom.current().nextInt(COLS * ROWS);
		} while (body.contains(food));
	}

	void tick() {
		if (over || ++wait < Math.max(2, 5 - score / 8)) {
			return;
		}
		wait = 0;
		dir = turned;
		int head = body.getLast();
		int x = head % COLS + (dir == 0 ? 1 : dir == 2 ? -1 : 0);
		int y = head / COLS + (dir == 1 ? 1 : dir == 3 ? -1 : 0);
		int next = cell(x, y);
		boolean eats = next == food;
		if (!eats) {
			body.poll();
		}
		if (x < 0 || y < 0 || x >= COLS || y >= ROWS || body.contains(next)) {
			over = true;
			dev.flowza.flow.social.Quests.best("snake", score);
			if (score > FlowClient.CONFIG.snakeBest) {
				FlowClient.CONFIG.snakeBest = score;
				FlowClient.CONFIG.save();
			}
			return;
		}
		body.add(next);
		if (eats) {
			score++;
			placeFood();
		}
	}

	boolean key(int key) {
		int want = switch (key) {
			case InputConstants.KEY_RIGHT, InputConstants.KEY_D -> 0;
			case InputConstants.KEY_DOWN, InputConstants.KEY_S -> 1;
			case InputConstants.KEY_LEFT, InputConstants.KEY_A -> 2;
			case InputConstants.KEY_UP, InputConstants.KEY_W -> 3;
			case InputConstants.KEY_SPACE, InputConstants.KEY_RETURN -> 4;
			default -> -1;
		};
		if (want == -1) {
			return false;
		}
		if (over) {
			restart();
		} else if (want < 4 && (want + 2) % 4 != dir) {
			turned = want;
		}
		return true;
	}

	void draw(GuiGraphicsExtractor g, Theme t, int x, int y, int w, int h) {
		int size = Math.min(w / COLS, (h - 16) / ROWS);
		int left = x + (w - size * COLS) / 2;
		int top = y + 14;
		Draw.text(g, "Score " + score, left, y + 2, t.text());
		String best = "Best " + FlowClient.CONFIG.snakeBest;
		Draw.text(g, best, left + size * COLS - Draw.width(best), y + 2, t.muted());
		g.fill(left, top, left + size * COLS, top + size * ROWS, t.deep());
		int i = 0;
		for (int c : body) {
			int color = ++i == body.size() ? t.accent() : t.second();
			g.fill(left + c % COLS * size, top + c / COLS * size, left + (c % COLS + 1) * size - 1, top + (c / COLS + 1) * size - 1, color);
		}
		if (!fresh) {
			Draw.round(g, left + food % COLS * size, top + food / COLS * size, size - 1, size - 1, size / 2, t.accent());
		}
		if (over) {
			int cy = top + size * ROWS / 2;
			Draw.center(g, fresh ? "Snake" : "Crunch!", x + w / 2, cy - 12, t.text());
			Draw.center(g, "Press space", x + w / 2, cy + 2, t.muted());
		}
	}
}