package dev.flowza.flow.rec;

import com.google.gson.Gson;
import dev.flowza.flow.FlowClient;
import dev.flowza.flow.FlowConfig;
import dev.flowza.flow.ui.Draw;
import dev.flowza.flow.ui.FlowMenuScreen;
import dev.flowza.flow.ui.Theme;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Util;
import org.lwjgl.sdl.SDLProperties;
import org.lwjgl.sdl.SDLVideo;

/** Flow Recorder: recordings, instant replay and automatic clips. */
public final class Recorder {
	private static final Gson GSON = new Gson();
	private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH-mm-ss");
	private static final ExecutorService WORK = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "Flow recorder");
		t.setDaemon(true);
		return t;
	});

	private static Capture capture;
	private static String madeWith = "";
	/** The recording that is going on, if any. */
	private static Clip take;
	private static boolean paused;
	private static long countdown;
	private static long retryAt;
	private static int failures;
	private static int ticks;
	private static volatile String saved = "";

	private Recorder() {
	}

	public static void setup() {
		VideoTool.prepare(false);
		WORK.execute(Recorder::rescue);
		Highlights.setup();
	}

	static FlowConfig.Rec settings() {
		return FlowClient.CONFIG.rec;
	}

	static Path folder() {
		String own = settings().folder;
		return own.isBlank() ? Path.of(System.getProperty("user.home"), "Videos", "Flow") : Path.of(own);
	}

	public static boolean recording() {
		return take != null;
	}

	public static boolean paused() {
		return paused;
	}

	/** Whether the last moments can be saved. */
	public static boolean replaying() {
		return settings().replay && capture != null;
	}

	public static String lastSaved() {
		return saved;
	}

	/** How long the current recording is, in seconds. */
	public static double length() {
		if (take == null || capture == null) {
			return 0;
		}
		double sum = 0;
		for (double[] r : take.ranges) {
			sum += Math.min(r[1], capture.now()) - r[0];
		}
		return sum;
	}

	static float level(String track) {
		return capture == null ? 0 : capture.level(track);
	}

	// ---- what the keys and buttons do ----

	private static boolean needsTool() {
		if (VideoTool.ready()) {
			return false;
		}
		Minecraft mc = Minecraft.getInstance();
		mc.gui.setScreen(FlowMenuScreen.at(mc.gui.screen() instanceof FlowMenuScreen ? null : mc.gui.screen(), "Record"));
		return true;
	}

	public static void toggle() {
		if (take != null) {
			finish();
		} else if (countdown != 0) {
			countdown = 0;
		} else if (!needsTool()) {
			if (settings().countdown) {
				countdown = Util.getMillis();
			} else {
				begin();
			}
		}
	}

	private static void begin() {
		countdown = 0;
		if (capture == null && !open()) {
			return;
		}
		paused = false;
		take = new Clip("Recording " + LocalDateTime.now().format(STAMP), capture, copy());
		take.ranges.add(new double[] {capture.now(), Double.MAX_VALUE});
		note();
	}

	/** Writes down what is being recorded, so a crash doesn't lose it. */
	private static void note() {
		try {
			take.remember(capture.dir);
		} catch (IOException e) {
			FlowClient.LOG.warn("Could not write down the recording", e);
		}
	}

	public static void pause() {
		if (take == null) {
			return;
		}
		paused = !paused;
		if (paused) {
			take.ranges.getLast()[1] = capture.now();
		} else {
			take.ranges.add(new double[] {capture.now(), Double.MAX_VALUE});
		}
		note();
	}

	public static void mark(String name) {
		if (take != null && !paused) {
			take.marks.add(new Clip.Mark(capture.now(), name));
			note();
		}
	}

	/** The key for marking a moment. */
	public static void mark() {
		if (take == null) {
			say("Start a recording first, then mark moments in it.");
		} else {
			mark("Moment " + (take.marks.size() + 1));
			say("Moment marked. It becomes a chapter in the video.");
		}
	}

	private static void finish() {
		Clip clip = take;
		Capture from = capture;
		take = null;
		if (!paused) {
			clip.ranges.getLast()[1] = from.now();
		}
		paused = false;
		save(clip, from);
	}

	/** Saves the last moments. */
	public static void saveReplay(String name, int seconds) {
		if (needsTool()) {
			return;
		}
		if (!settings().replay) {
			say("Turn on instant replay first: Flow menu, Record.");
			return;
		}
		if (capture == null) {
			say("Instant replay is just starting. Try again in a moment.");
			return;
		}
		Clip clip = new Clip(name + " " + LocalDateTime.now().format(STAMP), capture, copy());
		clip.ranges.add(new double[] {Math.max(0, capture.now() - seconds), capture.now()});
		save(clip, capture);
	}

	private static FlowConfig.Rec copy() {
		return GSON.fromJson(GSON.toJson(settings()), FlowConfig.Rec.class);
	}

	private static void save(Clip clip, Capture from) {
		from.saving.incrementAndGet();
		Path folder = folder();
		WORK.execute(() -> {
			try {
				from.reach(clip.ranges.getLast()[1]);
				Path file = clip.save(from.dir, from.segments(), folder);
				saved = file.getFileName().toString();
				tell(clip.name.replaceFirst(" \\d{4}-.*", "") + " saved.");
				Library.refresh();
			} catch (Exception e) {
				FlowClient.LOG.warn("Could not save {}", clip.name, e);
				tell("That clip could not be saved.");
			} finally {
				try {
					// Nothing is left to rescue once a recording is saved.
					if (clip.name.startsWith("Recording")) {
						Files.deleteIfExists(from.dir.resolve("recording.json"));
					}
				} catch (IOException ignored) {
					// Saved twice at worst.
				}
				from.saving.decrementAndGet();
			}
		});
	}

	static void say(String text) {
		FlowClient.phone().say(text);
	}

	static void tell(String text) {
		Minecraft.getInstance().execute(() -> say(text));
	}

	// ---- keeping the capture running ----

	private static String signature() {
		FlowConfig.Rec r = settings();
		return r.fps + "," + r.height + "," + r.quality + "," + r.hevc + "," + r.game + "," + r.others + "," + r.mic;
	}

	private static boolean open() {
		var window = Minecraft.getInstance().getWindow();
		long handle = SDLProperties.SDL_GetPointerProperty(SDLVideo.SDL_GetWindowProperties(window.handle()), SDLVideo.SDL_PROP_WINDOW_WIN32_HWND_POINTER, 0);
		try {
			capture = new Capture(settings(), handle, window.getWidth(), window.getHeight());
			madeWith = signature();
			return true;
		} catch (IOException e) {
			FlowClient.LOG.warn("The recorder did not start", e);
			say("The recorder did not start.");
			return false;
		}
	}

	public static void tick(Minecraft mc) {
		while (FlowClient.recordKey.consumeClick()) {
			toggle();
		}
		while (FlowClient.clipKey.consumeClick()) {
			saveReplay("Clip", settings().replaySeconds);
		}
		while (FlowClient.pauseKey.consumeClick()) {
			pause();
		}
		while (FlowClient.markKey.consumeClick()) {
			mark();
		}
		Highlights.tick(mc);
		if (!VideoTool.ready()) {
			return;
		}
		if (capture != null && !capture.alive() && capture.saving.get() == 0) {
			FlowClient.LOG.warn("The recorder stopped by itself, see {}", capture.dir.resolve("video.log"));
			if (take != null) {
				finish();
				return;
			}
			capture.stop();
			capture = null;
			retryAt = Util.getMillis() + 5000;
			if (++failures >= 3 && settings().replay) {
				settings().replay = false;
				say("Instant replay keeps stopping, so it is off now.");
			}
		}
		boolean wanted = take != null || settings().replay && mc.level != null;
		if (capture != null && take == null && capture.saving.get() == 0 && (!wanted || !madeWith.equals(signature()))) {
			capture.close();
			capture = null;
		}
		if (wanted && capture == null && Util.getMillis() >= retryAt) {
			retryAt = Util.getMillis() + 3000;
			open();
		}
		if (capture != null && take == null && capture.saving.get() == 0 && ++ticks % 100 == 0) {
			capture.forget(capture.now() - settings().replaySeconds - 5);
			failures = capture.now() > 60 ? 0 : failures;
		}
	}

	/** Called when the game closes. A running recording is saved first. */
	public static void close() {
		if (take != null) {
			finish();
		}
		WORK.shutdown();
		try {
			WORK.awaitTermination(60, java.util.concurrent.TimeUnit.SECONDS);
		} catch (InterruptedException ignored) {
			// It is rescued at the next start.
		}
		if (capture != null) {
			capture.stop();
			for (int i = 0; i < 20 && capture.alive(); i++) {
				try {
					Thread.sleep(50);
				} catch (InterruptedException e) {
					break;
				}
			}
			Capture.erase(capture.dir);
		}
	}

	/** Looks for recordings a crash cut off, and saves them after all. */
	private static void rescue() {
		if (!Files.isDirectory(Capture.CACHE)) {
			return;
		}
		List<Path> old;
		try (Stream<Path> dirs = Files.list(Capture.CACHE)) {
			old = dirs.filter(d -> d.getFileName().toString().matches("\\d+_\\d+")
				&& ProcessHandle.of(Long.parseLong(d.getFileName().toString().split("_")[0])).isEmpty()).toList();
		} catch (IOException e) {
			return;
		}
		for (Path dir : old) {
			if (Files.exists(dir.resolve("recording.json"))) {
				try {
					for (int i = 0; i < 300 && !VideoTool.ready(); i++) {
						Thread.sleep(100);
					}
					if (!VideoTool.ready()) {
						return;
					}
					Clip clip = Clip.recall(dir);
					clip.name = clip.name.replace("Recording", "Rescued recording");
					Path file = clip.save(dir, Clip.pieces(dir), folder());
					saved = file.getFileName().toString();
					tell("Flow rescued the recording from before the game closed.");
				} catch (Exception e) {
					FlowClient.LOG.warn("Could not rescue {}", dir, e);
				}
			}
			Capture.erase(dir);
		}
	}

	// ---- on screen ----

	/** The countdown before a recording. */
	public static void draw(GuiGraphicsExtractor g) {
		if (countdown == 0) {
			return;
		}
		float t = (Util.getMillis() - countdown) / 1000f;
		int left = 3 - (int) t;
		if (left <= 0) {
			begin();
			return;
		}
		float in = Math.min(1, t % 1 * 5);
		Draw.block(g, g.guiWidth() / 2f, g.guiHeight() / 2f - 30, 46 + 10 * (1 - in), Draw.alpha(Theme.get().panel(), 0.85f * in));
		Draw.bigCenter(g, String.valueOf(left), g.guiWidth() / 2f, g.guiHeight() / 2f - 41, 2.6f, Theme.get().text());
	}
}
