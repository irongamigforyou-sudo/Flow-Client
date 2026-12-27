package dev.flowza.flow.rec;

import com.google.gson.Gson;
import dev.flowza.flow.FlowConfig;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Everything needed to put a video together from recorded pieces. Also kept on disk, to rescue it after a crash. */
final class Clip {
	/** A moment worth jumping to. */
	record Mark(double at, String name) {
	}

	/** Which part of the clip a run of pieces covers. */
	private record Part(double from, double to) {
	}

	private static final Gson GSON = new Gson();

	String name;
	String codec;
	List<String> tracks;
	/** From and to, in seconds since the capture began. A pause leaves a gap. */
	List<double[]> ranges = new ArrayList<>();
	List<Mark> marks = new ArrayList<>();
	FlowConfig.Rec settings;

	Clip(String name, Capture capture, FlowConfig.Rec settings) {
		this.name = name;
		this.codec = capture.codec;
		this.tracks = capture.tracks();
		this.settings = settings;
	}

	void remember(Path dir) throws IOException {
		Files.writeString(dir.resolve("recording.json"), GSON.toJson(this));
	}

	static Clip recall(Path dir) throws IOException {
		return GSON.fromJson(Files.readString(dir.resolve("recording.json")), Clip.class);
	}

	static List<Capture.Segment> pieces(Path dir) throws IOException {
		return Files.readAllLines(dir.resolve("pieces.csv")).stream().map(l -> l.split(",")).filter(p -> p.length == 3)
			.map(p -> new Capture.Segment(p[0], Double.parseDouble(p[1]), Double.parseDouble(p[2]))).toList();
	}

	/** Joins the pieces into one video without packing the picture again, so this is quick and loses nothing. */
	Path save(Path dir, List<Capture.Segment> all, Path folder) throws IOException {
		StringBuilder list = new StringBuilder("ffconcat version 1.0\n");
		List<Part> parts = new ArrayList<>();
		int next = 0;
		for (double[] range : ranges) {
			double from = -1;
			double to = -1;
			while (next < all.size() && all.get(next).from() < range[1]) {
				Capture.Segment s = all.get(next++);
				if (s.to() <= range[0]) {
					continue;
				}
				from = from < 0 ? s.from() : from;
				to = s.to();
				list.append("file ").append(s.file()).append("\nduration ").append(String.format(Locale.ROOT, "%.6f", s.to() - s.from())).append('\n');
			}
			if (from >= 0) {
				parts.add(new Part(from, to));
			}
		}
		if (parts.isEmpty()) {
			throw new IOException("Nothing was recorded");
		}
		String id = Long.toString(System.nanoTime(), 36);
		Path listing = dir.resolve(id + ".txt");
		Path chapters = dir.resolve(id + ".meta");
		Files.writeString(listing, list);
		Files.writeString(chapters, chapters(parts));
		List<String> c = VideoTool.command("-f", "concat", "-i", listing.getFileName().toString(), "-f", "ffmetadata", "-i", chapters.getFileName().toString());
		StringBuilder filter = new StringBuilder();
		List<String> ends = new ArrayList<>();
		int input = 2;
		for (String track : tracks) {
			StringBuilder joined = new StringBuilder();
			for (Part p : parts) {
				int first = (int) (p.from / Track.PIECE_SECONDS);
				List<String> files = new ArrayList<>();
				for (int i = first; i <= (int) (p.to / Track.PIECE_SECONDS); i++) {
					if (Files.exists(dir.resolve(track + i + ".pcm"))) {
						files.add(track + i + ".pcm");
					}
				}
				if (files.isEmpty()) {
					c.addAll(List.of("-f", "lavfi", "-t", seconds(p.to - p.from), "-i", "anullsrc=r=48000:cl=stereo"));
				} else {
					c.addAll(List.of("-f", "s16le", "-ar", "48000", "-ac", "2", "-ss", seconds(p.from - first * Track.PIECE_SECONDS), "-t", seconds(p.to - p.from),
						"-i", "concat:" + String.join("|", files)));
				}
				filter.append('[').append(input).append(":a]apad=whole_dur=").append(seconds(p.to - p.from)).append("[p").append(input).append("];");
				joined.append("[p").append(input++).append(']');
			}
			filter.append(joined).append("concat=n=").append(parts.size()).append(":v=0:a=1,volume=").append(String.format(Locale.ROOT, "%.2f", volume(track)));
			if (settings.separate) {
				filter.append(",asplit=2[").append(track).append("][").append(track).append("_own];");
			} else {
				filter.append('[').append(track).append("];");
			}
			ends.add("[" + track + "]");
		}
		Files.createDirectories(folder);
		Path out = free(folder, name, ".mp4");
		Path part = dir.resolve(id + ".mp4");
		c.addAll(List.of("-map", "0:v", "-map_metadata", "1", "-map_chapters", "1", "-c:v", "copy"));
		if (codec.startsWith("hevc")) {
			c.addAll(List.of("-tag:v", "hvc1"));
		}
		if (!ends.isEmpty()) {
			filter.append(String.join("", ends)).append("amix=inputs=").append(ends.size()).append(":normalize=0,alimiter=limit=0.95:level=0:latency=1[mix]");
			// The mix comes first, so every player picks it. The rest are for editing.
			int at = c.indexOf("-map");
			c.addAll(at, List.of("-filter_complex", filter.toString()));
			c.addAll(List.of("-map", "[mix]", "-metadata:s:a:0", "title=Everything"));
			for (int i = 0; settings.separate && i < tracks.size(); i++) {
				c.addAll(List.of("-map", "[" + tracks.get(i) + "_own]", "-metadata:s:a:" + (i + 1), "title=" + tracks.get(i)));
			}
			c.addAll(List.of("-c:a", "aac", "-b:a", "192k"));
		}
		c.addAll(List.of("-movflags", "+faststart", part.toString()));
		try {
			VideoTool.run(c, dir, 1800);
			Files.move(part, out);
		} finally {
			Files.deleteIfExists(part);
			Files.deleteIfExists(listing);
			Files.deleteIfExists(chapters);
		}
		return out;
	}

	private float volume(String track) {
		return switch (track) {
			case "game" -> settings.gameVolume;
			case "others" -> settings.othersVolume;
			default -> settings.micVolume;
		};
	}

	private static String seconds(double value) {
		return String.format(Locale.ROOT, "%.6f", Math.max(0, value));
	}

	private String chapters(List<Part> parts) {
		StringBuilder s = new StringBuilder(";FFMETADATA1\ntitle=").append(name.replaceAll("([=;#\\\\])", "\\\\$1")).append('\n');
		List<Mark> placed = new ArrayList<>();
		double before = 0;
		for (Part p : parts) {
			for (Mark mark : marks) {
				if (mark.at >= p.from && mark.at < p.to) {
					placed.add(new Mark(before + mark.at - p.from, mark.name));
				}
			}
			before += p.to - p.from;
		}
		if (placed.isEmpty()) {
			return s.toString();
		}
		placed.addFirst(new Mark(0, "Start"));
		for (int i = 0; i < placed.size(); i++) {
			double end = i + 1 < placed.size() ? placed.get(i + 1).at : before;
			s.append("[CHAPTER]\nTIMEBASE=1/1000\nSTART=").append((long) (placed.get(i).at * 1000)).append("\nEND=").append((long) (end * 1000)).append("\ntitle=").append(placed.get(i).name).append('\n');
		}
		return s.toString();
	}

	/** A file name nobody uses yet. */
	static Path free(Path folder, String name, String ending) {
		Path file = folder.resolve(name + ending);
		for (int i = 2; Files.exists(file); i++) {
			file = folder.resolve(name + " (" + i + ")" + ending);
		}
		return file;
	}
}
