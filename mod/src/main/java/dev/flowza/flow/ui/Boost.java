package dev.flowza.flow.ui;

import dev.flowza.flow.FlowClient;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Util;

/** Tries every quality level in the world you are in and keeps the best looking one that is fast enough. */
public final class Boost {
	private static final long SETTLE = 1700;
	private static final long MEASURE = 1700;
	private static final float[] FRAMES = new float[20_000];

	private static int level = -1;
	private static int from;
	private static long started;
	private static long lastFrame;
	private static int count;
	private static int best;
	private static double bestFps;
	private static String result = "";
	private static long resultAt;

	private Boost() {
	}

	public static boolean running() {
		return level >= 0;
	}

	public static String result() {
		return result;
	}

	public static void start() {
		Performance.keepOld();
		from = Performance.LEVELS.length - 1;
		best = -1;
		bestFps = 0;
		go(from);
	}

	private static void go(int next) {
		level = next;
		Performance.apply(Performance.LEVELS[next]);
		started = Util.getMillis();
		count = 0;
	}

	/** Called for every frame that is drawn. */
	public static void frame() {
		if (level < 0) {
			return;
		}
		long now = Util.getNanos();
		if (Util.getMillis() - started > SETTLE && count < FRAMES.length) {
			FRAMES[count++] = (now - lastFrame) / 1_000_000f;
		}
		lastFrame = now;
	}

	/** Works up from the fastest level and stops at the first that is too slow. */
	public static void tick(Minecraft mc) {
		if (level < 0) {
			return;
		}
		if (mc.level == null) {
			level = -1;
			Performance.undo();
			return;
		}
		if (Util.getMillis() - started < SETTLE + MEASURE || count < 10) {
			return;
		}
		double total = 0;
		for (int i = 0; i < count; i++) {
			total += FRAMES[i];
		}
		Arrays.sort(FRAMES, 0, count);
		double fps = count * 1000 / total;
		double slow = 1000 / FRAMES[Math.max(0, count - 1 - count / 100)];
		FlowClient.LOG.info("Boost: {} runs at {} fps, slowest moments {} fps", Performance.LEVELS[level].name(), Math.round(fps), Math.round(slow));
		boolean fine = fps >= FlowClient.CONFIG.boostGoal;
		if (fine || best < 0) {
			best = level;
			bestFps = fps;
		}
		if (fine && level > 0) {
			go(level - 1);
			return;
		}
		level = -1;
		Performance.apply(Performance.LEVELS[best]);
		result = Performance.LEVELS[best].name() + " fits this PC best, at about " + Math.round(bestFps) + " fps.";
		resultAt = Util.getMillis();
	}

	/** Shows how far the test is while it runs, and what it found afterwards. */
	public static void draw(GuiGraphicsExtractor g) {
		boolean done = level < 0;
		if (done && (resultAt == 0 || Util.getMillis() - resultAt > 7000)) {
			return;
		}
		Theme t = Theme.get();
		String title = done ? "Boost finished" : "Testing " + Performance.LEVELS[level].name();
		String text = done ? result : "Hold still for a moment, right now " + Minecraft.getInstance().getFps() + " fps";
		int w = Math.max(200, Draw.width(text) + 44);
		int x = (g.guiWidth() - w) / 2;
		Draw.round(g, x, 8, w, 40, 10, t.deep());
		Draw.block(g, x + 19, 28, 24, t.accent());
		Draw.icon(g, done ? Icon.CHECK : Icon.BOLT, x + 19, 28, 15, t.onAccent());
		Draw.text(g, title, x + 37, 15, t.text());
		Draw.text(g, text, x + 37, 27, t.muted());
		if (!done) {
			double part = Math.min(1, (Util.getMillis() - started) / (double) (SETTLE + MEASURE));
			double share = (from - level + part) / Performance.LEVELS.length;
			Draw.round(g, x + 37, 40, w - 47, 3, 1, t.key());
			Draw.round(g, x + 37, 40, (int) ((w - 47) * share), 3, 1, t.accent());
		}
	}
}
