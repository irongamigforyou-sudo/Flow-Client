package dev.flowza.flow.rec;

import dev.flowza.flow.FlowClient;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** FFmpeg, the free program that packs pictures and sound into a video. Fetched once, when the player asks for it. */
final class VideoTool {
	static final Path HOME = Path.of(System.getProperty("user.home"), ".flowclient", "ffmpeg");
	private static final String FROM = "https://github.com/BtbN/FFmpeg-Builds/releases/download/latest/";
	private static final String ZIP = "ffmpeg-master-latest-win64-gpl.zip";
	private static final Pattern LENGTH = Pattern.compile("Duration: (\\d+):(\\d+):(\\d+\\.\\d+)");

	private static final Set<String> ENCODERS = new LinkedHashSet<>();
	private static volatile Path exe;
	private static volatile boolean ready;
	private static volatile boolean busy;
	private static volatile float progress;
	private static volatile String problem = "";

	private VideoTool() {
	}

	static boolean windows() {
		return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
	}

	static boolean ready() {
		return ready;
	}

	static boolean busy() {
		return busy;
	}

	static float progress() {
		return progress;
	}

	static String problem() {
		return problem;
	}

	/** Looks for the tool, and fetches it if that was asked for. */
	static void prepare(boolean fetch) {
		if (busy || ready || !windows()) {
			return;
		}
		busy = true;
		problem = "";
		Thread.ofPlatform().daemon().name("Flow video tool").start(() -> {
			try {
				exe = find();
				if (exe == null && fetch) {
					fetch();
					exe = find();
				}
				if (exe != null) {
					tryEncoders();
					ready = !ENCODERS.isEmpty();
				}
			} catch (Exception e) {
				FlowClient.LOG.warn("Could not set up the video tool", e);
				problem = "That didn't work. Check your internet and try again.";
			} finally {
				busy = false;
				progress = 0;
			}
		});
	}

	private static Path find() throws Exception {
		List<Path> places = new ArrayList<>(List.of(HOME.resolve("ffmpeg.exe")));
		for (String dir : System.getenv().getOrDefault("PATH", "").split(File.pathSeparator)) {
			if (!dir.isBlank() && dir.indexOf('"') < 0) {
				places.add(Path.of(dir.trim(), "ffmpeg.exe"));
			}
		}
		for (Path place : places) {
			// Older versions cannot record a window straight from the graphics card.
			if (Files.isRegularFile(place) && run(List.of(place.toString(), "-hide_banner", "-filters"), null, 20).contains(" gfxcapture ")) {
				return place;
			}
		}
		return null;
	}

	private static void fetch() throws Exception {
		Files.createDirectories(HOME);
		HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(20)).build();
		String sums = http.send(HttpRequest.newBuilder(URI.create(FROM + "checksums.sha256")).build(), HttpResponse.BodyHandlers.ofString()).body();
		String wanted = sums.lines().filter(l -> l.endsWith(" " + ZIP) || l.endsWith("*" + ZIP)).map(l -> l.substring(0, 64)).findFirst()
			.orElseThrow(() -> new IOException("No checksum for " + ZIP));
		Path zip = HOME.resolve("download.part");
		try {
			HttpResponse<InputStream> got = http.send(HttpRequest.newBuilder(URI.create(FROM + ZIP)).build(), HttpResponse.BodyHandlers.ofInputStream());
			if (got.statusCode() != 200) {
				throw new IOException("HTTP " + got.statusCode());
			}
			long size = got.headers().firstValueAsLong("content-length").orElse(200_000_000);
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			try (InputStream in = got.body(); var out = Files.newOutputStream(zip)) {
				byte[] some = new byte[1 << 16];
				long done = 0;
				for (int n; (n = in.read(some)) > 0;) {
					out.write(some, 0, n);
					digest.update(some, 0, n);
					done += n;
					progress = Math.min(1, (float) done / size);
				}
			}
			if (!HexFormat.of().formatHex(digest.digest()).equalsIgnoreCase(wanted)) {
				throw new IOException("The download is damaged");
			}
			try (ZipInputStream in = new ZipInputStream(Files.newInputStream(zip))) {
				for (ZipEntry entry; (entry = in.getNextEntry()) != null;) {
					if (entry.getName().endsWith("/bin/ffmpeg.exe")) {
						Path part = HOME.resolve("ffmpeg.part");
						Files.copy(in, part, StandardCopyOption.REPLACE_EXISTING);
						Files.move(part, HOME.resolve("ffmpeg.exe"), StandardCopyOption.REPLACE_EXISTING);
						return;
					}
				}
			}
			throw new IOException("ffmpeg.exe is not in the download");
		} finally {
			Files.deleteIfExists(zip);
		}
	}

	private static void tryEncoders() {
		ENCODERS.clear();
		for (String maker : new String[] {"nvenc", "amf", "qsv"}) {
			for (String codec : new String[] {"h264", "hevc"}) {
				if (works(codec + "_" + maker)) {
					ENCODERS.add(codec + "_" + maker);
				}
			}
			if (!ENCODERS.isEmpty()) {
				return;
			}
		}
		if (works("libx264")) {
			ENCODERS.add("libx264");
		}
	}

	private static boolean works(String encoder) {
		try {
			run(command("-f", "lavfi", "-i", "color=black:s=640x360:r=30:d=0.2", "-c:v", encoder, "-f", "null", "-"), null, 20);
			return true;
		} catch (IOException e) {
			return false;
		}
	}

	/** The best encoder this PC has. */
	static String encoder(boolean hevc) {
		return ENCODERS.contains("hevc_" + maker()) && hevc ? "hevc_" + maker() : ENCODERS.iterator().next();
	}

	private static String maker() {
		String first = ENCODERS.isEmpty() ? "" : ENCODERS.iterator().next();
		return first.substring(first.indexOf('_') + 1);
	}

	/** What does the work, in words. */
	static String about() {
		return switch (maker()) {
			case "nvenc" -> "Your NVIDIA card does the recording, so it barely costs FPS.";
			case "amf" -> "Your AMD card does the recording, so it barely costs FPS.";
			case "qsv" -> "Your Intel graphics do the recording, so it barely costs FPS.";
			default -> "Your processor does the recording. 30 fps and 720p are the lightest.";
		};
	}

	/** Quality goes from 0, small files, to 2, the best looking. */
	static List<String> video(String encoder, int quality) {
		String q = String.valueOf(new int[] {28, 23, 18}[Math.clamp(quality, 0, 2)]);
		List<String> a = new ArrayList<>(List.of("-c:v", encoder));
		if (encoder.endsWith("nvenc")) {
			a.addAll(List.of("-preset", "p4", "-tune", "hq", "-rc", "vbr", "-cq", q, "-b:v", "0", "-forced-idr", "1"));
		} else if (encoder.endsWith("amf")) {
			a.addAll(List.of("-quality", "balanced", "-rc", "cqp", "-qp_i", q, "-qp_p", q, "-forced_idr", "1"));
		} else if (encoder.endsWith("qsv")) {
			a.addAll(List.of("-preset", "fast", "-global_quality", q, "-forced_idr", "1"));
		} else {
			a.addAll(List.of("-preset", "superfast", "-crf", q));
		}
		// Without frames that look ahead, every one-second piece starts exactly on time.
		a.addAll(List.of("-bf", "0"));
		return a;
	}

	static List<String> command(String... rest) {
		List<String> c = new ArrayList<>(List.of(exe.toString(), "-hide_banner", "-loglevel", "error", "-nostdin", "-y"));
		c.addAll(List.of(rest));
		return c;
	}

	/** Runs the tool to the end and returns what it wrote. */
	static String run(List<String> command, Path in, long seconds) throws IOException {
		ProcessBuilder b = new ProcessBuilder(command).redirectErrorStream(true);
		if (in != null) {
			b.directory(in.toFile());
		}
		Process p = b.start();
		StringBuilder said = new StringBuilder();
		Thread.ofVirtual().start(() -> {
			try {
				p.waitFor(seconds, TimeUnit.SECONDS);
			} catch (InterruptedException ignored) {
				// Stopped below either way.
			}
			p.destroyForcibly();
		});
		try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
			r.lines().forEach(l -> said.append(l).append('\n'));
		}
		try {
			if (p.waitFor() != 0) {
				throw new IOException("The video tool stopped: " + said);
			}
		} catch (InterruptedException e) {
			p.destroyForcibly();
			throw new IOException(e);
		}
		return said.toString();
	}

	/** How many seconds a video lasts. */
	static double length(Path video) throws IOException {
		String said = run(List.of(exe.toString(), "-hide_banner", "-nostdin", "-i", video.toString(), "-map", "0:v:0", "-c", "copy", "-f", "null", "-"), null, 60);
		Matcher m = LENGTH.matcher(said);
		if (!m.find()) {
			throw new IOException("No length in " + video);
		}
		return Integer.parseInt(m.group(1)) * 3600 + Integer.parseInt(m.group(2)) * 60 + Double.parseDouble(m.group(3));
	}
}
