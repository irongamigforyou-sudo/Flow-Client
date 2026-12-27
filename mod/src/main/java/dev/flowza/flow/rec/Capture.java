package dev.flowza.flow.rec;

import dev.flowza.flow.FlowClient;
import dev.flowza.flow.FlowConfig;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.TargetDataLine;

/**
 * Records the game window into one-second pieces of video plus pieces of sound. A clip or a recording is put together
 * from those pieces afterwards. FFmpeg takes the picture from the graphics card by itself, so the game never waits.
 */
final class Capture {
	/** One piece of video and when it plays, in seconds since the start. */
	record Segment(String file, double from, double to) {
	}

	static final Path CACHE = Path.of(System.getProperty("user.home"), ".flowclient", "recorder");

	final Path dir;
	final String codec;
	final AtomicInteger saving = new AtomicInteger();
	private final long started;
	private final List<Segment> segments = new ArrayList<>();
	private final List<Track> tracks = new ArrayList<>();
	private final Process process;
	private volatile boolean on = true;

	Capture(FlowConfig.Rec c, long window, int width, int height) throws IOException {
		dir = Files.createDirectories(CACHE.resolve(ProcessHandle.current().pid() + "_" + System.currentTimeMillis()));
		codec = VideoTool.encoder(c.hevc);
		int tall = c.height == 0 ? height : Math.min(c.height, height);
		int wide = (int) Math.round((double) width * tall / height);
		started = System.nanoTime();
		long millis = System.currentTimeMillis();
		String source = String.format(Locale.ROOT, "gfxcapture=hwnd=%d:capture_cursor=1:max_framerate=%d:width=%d:height=%d:resize_mode=scale_aspect:scale_mode=bicubic",
			window, c.fps, wide & ~1, tall & ~1);
		// Every picture carries the time it was taken, so sound can be matched to it later.
		String clock = ",setpts=(RTCTIME-" + millis + "000)/(TB*1000000),fps=" + c.fps;
		// These cards turn the picture into video colors by themselves, always this way, so say so in the file.
		String load = codec.endsWith("nvenc") || codec.endsWith("amf") ? ",setparams=range=tv:colorspace=bt470bg:color_primaries=bt709:color_trc=bt709" : ",hwdownload,format=bgra,format=" + (codec.endsWith("qsv") ? "nv12" : "yuv420p");
		List<String> command = VideoTool.command("-copyts", "-f", "lavfi", "-i", source + clock + load, "-an");
		// With its input left open, the tool ends by itself when the game is gone.
		command.remove("-nostdin");
		command.addAll(VideoTool.video(codec, c.quality));
		command.addAll(List.of("-g", String.valueOf(c.fps), "-force_key_frames", "expr:gte(t,n_forced)", "-f", "segment", "-segment_time", "1", "-segment_time_delta", "0.004",
			"-segment_format", "matroska", "-reset_timestamps", "1", "-segment_list", "pipe:1", "-segment_list_type", "csv", "v%06d.mkv"));
		process = new ProcessBuilder(command).directory(dir.toFile()).redirectError(dir.resolve("video.log").toFile()).start();
		Thread.ofPlatform().daemon().name("Flow recorder pieces").start(this::follow);
		long self = ProcessHandle.current().pid();
		if (c.game) {
			listen("game", t -> SoundTap.run(self, true, t, () -> on));
		}
		if (c.others) {
			listen("others", t -> SoundTap.run(self, false, t, () -> on));
		}
		if (c.mic) {
			listen("mic", this::mic);
		}
	}

	private interface Source {
		void feed(Track track) throws Throwable;
	}

	private void listen(String name, Source source) {
		Track track = new Track(dir, name, started);
		tracks.add(track);
		Thread.ofPlatform().daemon().name("Flow recorder " + name).priority(Thread.MAX_PRIORITY).start(() -> {
			try {
				source.feed(track);
			} catch (Throwable e) {
				FlowClient.LOG.warn("The recorder can't hear {}", name, e);
			} finally {
				track.close();
			}
		});
	}

	private void mic(Track track) throws Exception {
		AudioFormat format = new AudioFormat(Track.RATE, 16, 1, true, false);
		try (TargetDataLine line = AudioSystem.getTargetDataLine(format)) {
			line.open(format, Track.RATE / 5 * 2);
			line.start();
			byte[] one = new byte[Track.RATE / 50 * 2];
			byte[] two = new byte[one.length * 2];
			while (on) {
				int n = line.read(one, 0, one.length);
				for (int i = 0; i + 1 < n; i += 2) {
					two[i * 2] = two[i * 2 + 2] = one[i];
					two[i * 2 + 1] = two[i * 2 + 3] = one[i + 1];
				}
				track.write(two, n * 2);
				track.keepUp();
			}
		}
	}

	/** The video tool names every piece as soon as it is finished. */
	private void follow() {
		try (BufferedReader r = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
			for (String line; (line = r.readLine()) != null;) {
				String[] part = line.split(",");
				if (part.length != 3) {
					continue;
				}
				Segment s = new Segment(part[0], Double.parseDouble(part[1]), Double.parseDouble(part[2]));
				if (s.from == 0) {
					// The list always starts at zero, though the first picture comes a little later.
					Thread.sleep(150);
					s = new Segment(s.file, Math.max(0, s.to - VideoTool.length(dir.resolve(s.file))), s.to);
				}
				Files.writeString(dir.resolve("pieces.csv"), s.file + "," + s.from + "," + s.to + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
				synchronized (segments) {
					segments.add(s);
				}
			}
		} catch (Exception e) {
			if (on) {
				FlowClient.LOG.warn("Lost track of the recorder", e);
			}
		}
	}

	double now() {
		return (System.nanoTime() - started) / 1e9;
	}

	boolean alive() {
		return process.isAlive();
	}

	List<Segment> segments() {
		synchronized (segments) {
			return List.copyOf(segments);
		}
	}

	List<String> tracks() {
		return tracks.stream().map(t -> t.name).toList();
	}

	float level(String track) {
		return tracks.stream().filter(t -> t.name.equals(track)).findFirst().map(Track::level).orElse(0f);
	}

	/** Waits until everything up to this moment is on disk. */
	void reach(double time) throws InterruptedException {
		for (int i = 0; i < 80 && alive(); i++) {
			List<Segment> now = segments();
			if (!now.isEmpty() && now.getLast().to >= time) {
				break;
			}
			Thread.sleep(50);
		}
		// Sound arrives a touch later than the picture.
		Thread.sleep(150);
	}

	/** Throws away everything older than this moment. */
	void forget(double before) {
		synchronized (segments) {
			while (!segments.isEmpty() && segments.getFirst().to < before) {
				delete(dir.resolve(segments.removeFirst().file));
			}
		}
		int piece = (int) (before / Track.PIECE_SECONDS) - 1;
		for (Track t : tracks) {
			for (int i = piece; i >= 0 && delete(dir.resolve(t.name + i + ".pcm")); i--) {
				FlowClient.LOG.debug("Dropped old sound {}", i);
			}
		}
	}

	private static boolean delete(Path file) {
		try {
			return Files.deleteIfExists(file);
		} catch (IOException e) {
			return false;
		}
	}

	void stop() {
		on = false;
		process.destroyForcibly();
	}

	/** Stops and cleans up. */
	void close() {
		stop();
		Thread.ofVirtual().start(() -> {
			try {
				process.waitFor();
				Thread.sleep(500);
			} catch (InterruptedException ignored) {
				// Cleaned up at the next start instead.
			}
			erase(dir);
		});
	}

	static void erase(Path dir) {
		try (Stream<Path> files = Files.list(dir)) {
			files.forEach(Capture::delete);
		} catch (IOException e) {
			return;
		}
		delete(dir);
	}
}
