package dev.flowza.flow.rec;

import com.mojang.blaze3d.Blaze3D;
import dev.flowza.flow.FlowClient;
import dev.flowza.flow.FlowConfig;
import dev.flowza.flow.ui.Draw;
import dev.flowza.flow.ui.Field;
import dev.flowza.flow.ui.FlowScreen;
import dev.flowza.flow.ui.FlowScreen.Kind;
import dev.flowza.flow.ui.Icon;
import dev.flowza.flow.ui.Page;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.function.DoubleConsumer;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Util;

/** Flow Recorder's page in the Flow menu. */
public final class RecordPage extends Page {
	private static final int RED = 0xFFFF4D6A;
	private static final int[] LENGTHS = {15, 30, 60, 120, 300};
	private static final int[] FPS = {30, 60, 120};
	private static final int[] HEIGHTS = {0, 1440, 1080, 720};
	private static int tab;

	private final Library.Still still = new Library.Still();
	private final Field name = new Field(60, this::rename);
	private Library.Video open;
	private boolean ready;
	private double from;
	private double to;
	private boolean slow;
	private long sure;

	public RecordPage() {
		super("Record", Icon.RECORD);
		Library.refresh();
	}

	/** Shows one of the three parts: record, clips or settings. */
	public static void show(int which) {
		tab = which;
	}

	private static String key(KeyMapping key) {
		return key.isUnbound() ? "not set" : key.getTranslatedKeyMessage().getString();
	}

	static String time(double seconds) {
		int s = (int) Math.max(0, seconds);
		return s >= 3600 ? String.format("%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format("%d:%02d", s / 60, s % 60);
	}

	@Override
	public int draw(FlowScreen s, GuiGraphicsExtractor g, int x, int y, int w) {
		if (!VideoTool.windows()) {
			return s.note(g, x, y, w, "Flow Recorder only works on Windows for now.");
		}
		if (!VideoTool.ready()) {
			return tool(s, g, x, y, w);
		}
		y = s.choice(g, x, y, w, "", new String[] {"Record", "My clips", "Settings"}, tab, i -> {
			tab = i;
			close();
			s.toTop();
		});
		return switch (tab) {
			case 1 -> open == null ? clips(s, g, x, y, w) : edit(s, g, x, y, w);
			case 2 -> options(s, g, x, y, w);
			default -> record(s, g, x, y, w);
		};
	}

	private int tool(FlowScreen s, GuiGraphicsExtractor g, int x, int y, int w) {
		Draw.round(g, x, y, w, 104, 9, s.t.raised());
		Draw.block(g, x + 32, y + 32, 42, RED);
		Draw.icon(g, Icon.RECORD, x + 32, y + 32, 26, 0xFFFFFFFF);
		Draw.big(g, "Get Flow Recorder ready", x + 62, y + 13, 1.3f, s.t.text());
		String about = VideoTool.problem().isEmpty() ? "It needs FFmpeg, a free video tool. That is one download of about 200 MB." : VideoTool.problem();
		Draw.wrap(g, about, x + 62, y + 31, w - 72, s.t.muted());
		if (VideoTool.busy()) {
			Draw.round(g, x + 10, y + 82, w - 20, 8, 4, s.t.deep());
			Draw.round(g, x + 10, y + 82, Math.max(8, (int) ((w - 20) * VideoTool.progress())), 8, 4, s.t.accent());
			Draw.text(g, VideoTool.progress() > 0 ? "Downloading, " + (int) (VideoTool.progress() * 100) + "%" : "One moment", x + 10, y + 68, s.t.text());
		} else {
			s.button(g, x + 8, y + 74, w - 16, 22, Icon.PLUS, "Download it", Kind.ACCENT, () -> VideoTool.prepare(true));
		}
		return y + 110;
	}

	// ---- recording ----

	private int record(FlowScreen s, GuiGraphicsExtractor g, int x, int y, int w) {
		FlowConfig.Rec c = Recorder.settings();
		boolean on = Recorder.recording();
		boolean paused = Recorder.paused();
		Draw.round(g, x, y, w, 88, 9, s.t.raised());
		float beat = on && !paused ? 0.5f + 0.5f * (float) Math.sin(Util.getMillis() / 260.0) : 0;
		Draw.block(g, x + 32, y + 30, 40 + 3 * beat, on ? RED : s.t.key());
		Draw.icon(g, paused ? Icon.PAUSE : Icon.RECORD, x + 32, y + 30, 24, 0xFFFFFFFF);
		Draw.big(g, on ? time(Recorder.length()) + (paused ? " paused" : "") : "Ready to record", x + 62, y + 12, 1.5f, s.t.text());
		String under = on ? "Your video is saved even if the game crashes." : Recorder.replaying() ? key(FlowClient.clipKey) + " saves the last " + said(c.replaySeconds) + "." : "Press " + key(FlowClient.recordKey) + " any time while playing.";
		Draw.text(g, Draw.fit(under, w - 72), x + 62, y + 33, s.t.muted());
		int by = y + 58;
		if (on) {
			int each = (w - 32) / 3;
			s.button(g, x + 8, by, each, 22, Icon.STOP, "Stop", Kind.DANGER, Recorder::toggle);
			s.button(g, x + 16 + each, by, each, 22, paused ? Icon.PLAY : Icon.PAUSE, paused ? "Go on" : "Pause", Kind.QUIET, Recorder::pause);
			s.button(g, x + 24 + each * 2, by, each, 22, Icon.STAR, "Mark", Kind.QUIET, Recorder::mark);
		} else {
			int half = Recorder.replaying() ? (w - 24) / 2 : w - 16;
			s.button(g, x + 8, by, half, 22, Icon.RECORD, "Start recording", Kind.ACCENT, Recorder::toggle);
			if (Recorder.replaying()) {
				s.button(g, x + 16 + half, by, half, 22, Icon.REPLAY, "Save last " + said(c.replaySeconds), Kind.QUIET, () -> Recorder.saveReplay("Clip", c.replaySeconds));
			}
		}
		y += 97;
		y = s.toggle(g, x, y, w, "Instant replay", "Always keeps the last moments ready to save", () -> c.replay, () -> c.replay = !c.replay);
		if (c.replay) {
			y = s.choice(g, x, y, w, "Keep the last", new String[] {"15 s", "30 s", "1 min", "2 min", "5 min"}, index(LENGTHS, c.replaySeconds), i -> c.replaySeconds = LENGTHS[i]);
			int half = (w - 8) / 2;
			s.toggle(g, x, y, half, "Clip my kills", () -> c.clipKills, () -> c.clipKills = !c.clipKills);
			y = s.toggle(g, x + half + 8, y, half, "Clip my deaths", () -> c.clipDeaths, () -> c.clipDeaths = !c.clipDeaths);
		}
		y = s.heading(g, x, y + 2, "Sound");
		y = sound(s, g, x, y, w, "Game", "game", c.game, () -> c.game = !c.game, c.gameVolume, v -> c.gameVolume = (float) v * 2);
		y = sound(s, g, x, y, w, "Discord and music", "others", c.others, () -> c.others = !c.others, c.othersVolume, v -> c.othersVolume = (float) v * 2);
		y = sound(s, g, x, y, w, "My mic", "mic", c.mic, () -> c.mic = !c.mic, c.micVolume, v -> c.micVolume = (float) v * 2);
		if (c.others) {
			y = s.note(g, x, y, w, "This also records what your friends say in Discord. Tell them first.");
		}
		return y;
	}

	/** A sound that can be left out, with how loud it goes into the video and a light that shows it is heard. */
	private int sound(FlowScreen s, GuiGraphicsExtractor g, int x, int y, int w, String label, String track, boolean on, Runnable flip, float volume, DoubleConsumer set) {
		s.slider(g, x + 28, y, w - 28, label, on ? volume / 2 : 0, on ? Math.round(volume * 100) + "%" : "off", on ? set : v -> flip.run());
		s.button(g, x, y, 23, 23, track.equals("mic") ? on ? Icon.MIC : Icon.MIC_OFF : track.equals("game") ? Icon.SPEAKER : Icon.PEOPLE, "", on ? Kind.ACCENT : Kind.QUIET, flip);
		float level = on ? Math.min(1, Recorder.level(track) * 1.6f) : 0;
		if (level > 0.02f) {
			Draw.round(g, x + 34, y + 20, Math.max(2, (int) ((w - 40) * level)), 1, 0, s.t.second());
		}
		return y + 31;
	}

	private static String said(int seconds) {
		return seconds < 60 ? seconds + " seconds" : seconds == 60 ? "minute" : seconds / 60 + " minutes";
	}

	private static int index(int[] all, int value) {
		for (int i = 0; i < all.length; i++) {
			if (all[i] == value) {
				return i;
			}
		}
		return 0;
	}

	// ---- settings ----

	private int options(FlowScreen s, GuiGraphicsExtractor g, int x, int y, int w) {
		FlowConfig.Rec c = Recorder.settings();
		if (Recorder.recording()) {
			y = s.note(g, x, y + 2, w, "Changes start with your next recording.");
		}
		y = s.choice(g, x, y, w, "Looks", new String[] {"Simple", "Good", "Best"}, c.quality, i -> c.quality = i);
		y = s.choice(g, x, y, w, "Frames", new String[] {"30 fps", "60 fps", "120 fps"}, index(FPS, c.fps), i -> c.fps = FPS[i]);
		y = s.choice(g, x, y, w, "Size", new String[] {"Window", "1440p", "1080p", "720p"}, index(HEIGHTS, c.height), i -> c.height = HEIGHTS[i]);
		y = s.choice(g, x, y, w, "Format", new String[] {"Plays anywhere", "Smaller files"}, c.hevc ? 1 : 0, i -> c.hevc = i == 1);
		y = s.note(g, x, y + 1, w, VideoTool.about());
		y = s.toggle(g, x, y, w, "Countdown", "3, 2, 1 before a recording starts", () -> c.countdown, () -> c.countdown = !c.countdown);
		y = s.toggle(g, x, y, w, "Sounds on their own tracks", "For editing: game, Discord and mic apart", () -> c.separate, () -> c.separate = !c.separate);
		FlowConfig.Hud light = FlowClient.CONFIG.hud.get("recording");
		y = s.toggle(g, x, y, w, "Red dot while recording", "You can also see it in the video", () -> light.on, () -> light.on = !light.on);
		y = s.heading(g, x, y + 2, "Keys");
		return s.note(g, x, y, w, "This page: " + key(FlowClient.recorderKey) + ". Save the last moments: " + key(FlowClient.clipKey) + ". Record: " + key(FlowClient.recordKey) + ". Mark a moment: "
			+ key(FlowClient.markKey) + ". Pause: " + key(FlowClient.pauseKey) + ". Change them in Options, Controls.");
	}

	// ---- clips ----

	private int clips(FlowScreen s, GuiGraphicsExtractor g, int x, int y, int w) {
		List<Library.Video> all = Library.videos();
		s.button(g, x + w - 92, y, 92, 20, Icon.FOLDER, "Open folder", Kind.QUIET, RecordPage::folder);
		Draw.text(g, all.isEmpty() ? "" : all.size() == 1 ? "1 video" : all.size() + " videos", x + 2, y + 6, s.t.muted());
		y += 29;
		if (all.isEmpty()) {
			return s.note(g, x, y, w, "Nothing here yet. Press " + key(FlowClient.recordKey) + " to record, or turn on instant replay and press " + key(FlowClient.clipKey) + " after something good happens.");
		}
		int across = w > 330 ? 3 : 2;
		int cw = (w - 8 * (across - 1)) / across;
		int ph = cw * 9 / 16;
		for (int i = 0; i < all.size(); i++) {
			Library.Video v = all.get(i);
			int cx = x + i % across * (cw + 8);
			if (y + ph + 28 > 0 && y < s.height) {
				float warm = s.warm(cx, y, cw, ph + 26);
				Draw.round(g, cx, y, cw, ph + 26, 7, Draw.hot(s.t.raised(), warm));
				Library.Still picture = Library.still(v);
				if (picture == null || !picture.draw(g, cx + 3, y + 3, cw - 6, ph - 3)) {
					Draw.round(g, cx + 3, y + 3, cw - 6, ph - 3, 5, s.t.deep());
					Draw.icon(g, Icon.VIDEO, cx + cw / 2f, y + ph / 2f, 16, s.t.muted());
				}
				if (v.length >= 0) {
					String t = time(v.length);
					Draw.round(g, cx + cw - 11 - Draw.width(t), y + ph - 14, Draw.width(t) + 6, 12, 3, 0xB0000000);
					Draw.text(g, t, cx + cw - 8 - Draw.width(t), y + ph - 12, 0xFFFFFFFF);
				}
				// The date is below, so the name can do without it.
				Draw.text(g, Draw.fit(v.name().replaceFirst(" \\d{4}-\\d\\d-\\d\\d \\d\\d-\\d\\d-\\d\\d", ""), cw - 12), cx + 6, y + ph + 4, s.t.text());
				Draw.text(g, Draw.fit(ago(v.when) + ", " + Math.max(1, v.size >> 20) + " MB", cw - 12), cx + 6, y + ph + 14, s.t.muted());
				s.spot(cx, y, cw, ph + 26, () -> {
					open(v);
					s.toTop();
				});
			}
			y += i % across == across - 1 || i == all.size() - 1 ? ph + 34 : 0;
		}
		return y;
	}

	private static String ago(long when) {
		long minutes = (System.currentTimeMillis() - when) / 60_000;
		return minutes < 1 ? "just now" : minutes < 60 ? minutes + " min ago" : minutes < 1440 ? minutes / 60 + " h ago" : minutes / 1440 + (minutes < 2880 ? " day ago" : " days ago");
	}

	private static void folder() {
		try {
			Blaze3D.openPath(Files.createDirectories(Recorder.folder()));
		} catch (IOException e) {
			Recorder.say("The folder could not be opened.");
		}
	}

	void open(Library.Video v) {
		open = v;
		ready = false;
		slow = false;
		sure = 0;
		name.set(v.name());
	}

	private void close() {
		open = null;
		still.close();
	}

	private void rename(String text) {
		if (open != null && Library.rename(open, text)) {
			close();
		}
	}

	private int edit(FlowScreen s, GuiGraphicsExtractor g, int x, int y, int w) {
		Library.Video v = open;
		if (!ready && v.length > 0) {
			ready = true;
			from = 0;
			to = v.length;
			Library.look(v, v.length * 0.6, still);
		}
		s.button(g, x, y, 60, 20, Icon.CLOSE, "Back", Kind.QUIET, this::close);
		s.field(g, name, x + 68, y, w - 68 - 72, 20, "Name");
		s.button(g, x + w - 64, y, 64, 20, "Rename", Kind.QUIET, () -> rename(name.text()));
		y += 29;
		int ph = Math.min(w * 9 / 16, Math.max(90, s.height - 250));
		int pw = ph * 16 / 9;
		int px = x + (w - pw) / 2;
		Draw.round(g, x, y, w, ph + 6, 8, s.t.deep());
		Library.Still small = Library.still(v);
		if (!still.draw(g, px, y + 3, pw, ph) && small != null) {
			small.draw(g, px, y + 3, pw, ph);
		}
		float warm = s.warm(px, y + 3, pw, ph);
		Draw.block(g, px + pw / 2f, y + 3 + ph / 2f, 34 + 3 * warm, 0xA0000000);
		Draw.icon(g, Icon.PLAY, px + pw / 2f, y + 3 + ph / 2f, 16, 0xFFFFFFFF);
		s.spot(px, y + 3, pw, ph, () -> Blaze3D.openPath(v.file));
		y += ph + 14;
		if (!ready) {
			return s.note(g, x, y, w, "Opening the video.");
		}
		Draw.round(g, x, y, w, 36, 7, s.t.raised());
		int left = x + 10;
		int bar = w - 20;
		int a = left + (int) (bar * from / v.length);
		int b = left + (int) (bar * to / v.length);
		Draw.round(g, left, y + 9, bar, 6, 3, s.t.deep());
		Draw.round(g, a, y + 9, Math.max(4, b - a), 6, 3, s.t.accent());
		Draw.block(g, a, y + 12, 11, 0xFFFFFFFF);
		Draw.block(g, b, y + 12, 11, 0xFFFFFFFF);
		Draw.text(g, "From " + tenths(from), left, y + 23, s.t.muted());
		Draw.center(g, tenths((to - from) * (slow ? 2 : 1)) + " long", x + w / 2, y + 23, s.t.text());
		String end = "to " + tenths(to);
		Draw.text(g, end, x + w - 10 - Draw.width(end), y + 23, s.t.muted());
		// The nearer handle follows the pointer.
		s.drag(left, y + 2, bar, 20, share -> {
			double at = share * v.length;
			if (Math.abs(at - from) < Math.abs(at - to)) {
				from = Math.clamp(at, 0, Math.max(0, to - 0.5));
				Library.look(v, from, still);
			} else {
				to = Math.clamp(at, Math.min(v.length, from + 0.5), v.length);
				Library.look(v, Math.min(to, v.length - 0.1), still);
			}
		});
		y += 45;
		y = s.toggle(g, x, y, w, "Slow motion", () -> slow, () -> slow = !slow);
		if (Library.making()) {
			Draw.round(g, x, y, w, 22, 7, s.t.raised());
			Draw.center(g, "Making it" + ".".repeat((int) (Util.getMillis() / 400 % 4)), x + w / 2, y + 7, s.t.text());
		} else {
			int each = (w - 24) / 4;
			s.button(g, x, y, each, 22, Icon.CUT, "Save cut", Kind.ACCENT, () -> Library.make(v, from, to, slow, Library.Make.COPY));
			s.button(g, x + each + 8, y, each, 22, Icon.PHONE, "For phones", Kind.QUIET, () -> Library.make(v, from, to, slow, Library.Make.PHONE));
			s.button(g, x + (each + 8) * 2, y, each, 22, Icon.SCREEN, "GIF", Kind.QUIET, () -> {
				if (to - from > 30) {
					Recorder.say("GIFs can be 30 seconds at most. Cut it shorter first.");
				} else {
					Library.make(v, from, to, slow, Library.Make.GIF);
				}
			});
			boolean asking = Util.getMillis() - sure < 4000;
			s.button(g, x + (each + 8) * 3, y, each, 22, Icon.TRASH, asking ? "Sure?" : "Delete", asking ? Kind.DANGER : Kind.QUIET, () -> {
				if (asking) {
					close();
					Library.delete(v);
				} else {
					sure = Util.getMillis();
				}
			});
		}
		return s.note(g, x, y + 30, w, "Your original is kept. For phones makes an upright video for TikTok and Shorts.");
	}

	private static String tenths(double seconds) {
		return time(seconds) + "." + (int) (seconds * 10 % 10);
	}
}
