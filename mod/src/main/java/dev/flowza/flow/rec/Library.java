package dev.flowza.flow.rec;

import com.mojang.blaze3d.platform.NativeImage;
import dev.flowza.flow.FlowClient;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/** The saved videos: listing them, their pictures, and cutting them. */
final class Library {
	/** A video in the folder. Its length and picture are filled in once they are known. */
	static final class Video {
		final Path file;
		final long when;
		final long size;
		volatile double length = -1;
		private boolean asked;
		private Still still;

		Video(Path file, long when, long size) {
			this.file = file;
			this.when = when;
			this.size = size;
		}

		String name() {
			String n = file.getFileName().toString();
			return n.substring(0, n.lastIndexOf('.'));
		}
	}

	/** A picture out of a video. */
	static final class Still {
		private static int made;
		private final Identifier id = FlowClient.id("clip/" + made++);
		private DynamicTexture texture;

		private void show(NativeImage image) {
			texture = new DynamicTexture(() -> "Flow clip", image);
			// Registering under the same id closes the picture that was there.
			Minecraft.getInstance().getTextureManager().register(id, texture);
		}

		void close() {
			if (texture != null) {
				Minecraft.getInstance().getTextureManager().release(id);
				texture = null;
			}
		}

		/** Fills the rectangle, cutting off what doesn't fit. */
		boolean draw(GuiGraphicsExtractor g, int x, int y, int w, int h) {
			if (texture == null) {
				return false;
			}
			int tw = texture.getPixels().getWidth();
			int th = texture.getPixels().getHeight();
			int sw = Math.min(tw, th * w / h);
			int sh = Math.min(th, tw * h / w);
			g.blit(RenderPipelines.GUI_TEXTURED, id, x, y, (tw - sw) / 2f, (th - sh) / 2f, w, h, sw, sh, tw, th);
			return true;
		}
	}

	/** What to make out of a video. */
	enum Make {
		COPY, PHONE, GIF
	}

	private static final ExecutorService WORK = Executors.newFixedThreadPool(2, r -> {
		Thread t = new Thread(r, "Flow clips");
		t.setDaemon(true);
		t.setPriority(Thread.MIN_PRIORITY);
		return t;
	});
	private static List<Video> videos = List.of();
	private static volatile boolean making;
	private static Path wantedFile;
	private static double wantedAt;
	private static boolean looking;

	private Library() {
	}

	static List<Video> videos() {
		return videos;
	}

	static boolean making() {
		return making;
	}

	/** Looks in the folder again. */
	static void refresh() {
		Path folder = Recorder.folder();
		WORK.execute(() -> {
			List<Video> found = new ArrayList<>();
			if (Files.isDirectory(folder)) {
				try (Stream<Path> files = Files.list(folder)) {
					for (Path file : files.filter(f -> f.toString().toLowerCase(Locale.ROOT).endsWith(".mp4")).toList()) {
						found.add(new Video(file, Files.getLastModifiedTime(file).toMillis(), Files.size(file)));
					}
				} catch (IOException e) {
					FlowClient.LOG.warn("Could not look for videos in {}", folder, e);
				}
			}
			found.sort(Comparator.comparingLong((Video v) -> v.when).reversed());
			Minecraft.getInstance().execute(() -> {
				Map<Path, Video> old = new HashMap<>();
				videos.forEach(v -> old.put(v.file, v));
				videos = found.stream().map(v -> {
					Video known = old.get(v.file);
					if (known != null && known.when == v.when) {
						old.remove(v.file);
						return known;
					}
					return v;
				}).toList();
				old.values().forEach(v -> {
					if (v.still != null) {
						v.still.close();
					}
				});
			});
		});
	}

	/** The small picture of a video, once it has been made. */
	static Still still(Video v) {
		if (!v.asked && VideoTool.ready()) {
			v.asked = true;
			WORK.execute(() -> {
				try {
					v.length = VideoTool.length(v.file);
					NativeImage image = picture(v.file, v.length * 0.6, 320);
					Minecraft.getInstance().execute(() -> {
						Still s = new Still();
						s.show(image);
						v.still = s;
					});
				} catch (Exception e) {
					FlowClient.LOG.debug("No picture for {}", v.file, e);
				}
			});
		}
		return v.still;
	}

	/** Shows the picture at one moment. While one is being fetched only the newest wish is kept. */
	static void look(Video v, double at, Still into) {
		wantedFile = v.file;
		wantedAt = at;
		if (looking) {
			return;
		}
		looking = true;
		next(into);
	}

	private static void next(Still into) {
		Path file = wantedFile;
		double at = wantedAt;
		WORK.execute(() -> {
			NativeImage image = null;
			try {
				image = picture(file, at, 640);
			} catch (IOException e) {
				FlowClient.LOG.debug("No picture at {}", at, e);
			}
			NativeImage got = image;
			Minecraft.getInstance().execute(() -> {
				if (got != null) {
					into.show(got);
				}
				looking = false;
				if (!file.equals(wantedFile) || at != wantedAt) {
					looking = true;
					next(into);
				}
			});
		});
	}

	private static NativeImage picture(Path file, double at, int width) throws IOException {
		Path out = Files.createTempFile("flow-still", ".png");
		try {
			VideoTool.run(VideoTool.command("-ss", time(at), "-i", file.toString(), "-frames:v", "1", "-vf", "scale=" + width + ":-2", out.toString()), null, 30);
			return NativeImage.read(Files.readAllBytes(out));
		} finally {
			Files.deleteIfExists(out);
		}
	}

	private static String time(double seconds) {
		return String.format(Locale.ROOT, "%.3f", Math.max(0, seconds));
	}

	/** Makes a new file out of part of a video. The original stays as it is. */
	static void make(Video v, double from, double to, boolean slow, Make what) {
		if (making) {
			return;
		}
		making = true;
		Path folder = v.file.getParent();
		WORK.execute(() -> {
			Path part = null;
			try {
				String end = what == Make.GIF ? ".gif" : ".mp4";
				Path out = Clip.free(folder, v.name() + (what == Make.PHONE ? " phone" : what == Make.GIF ? "" : slow ? " slow" : " cut"), end);
				part = Files.createTempFile("flow-cut", end);
				List<String> c = VideoTool.command("-ss", time(from), "-t", time(to - from), "-i", v.file.toString(), "-map", "0:v:0");
				String speed = slow ? "setpts=2*PTS," : "";
				if (what == Make.GIF) {
					c.addAll(List.of("-vf", speed + "fps=15,scale=480:-2:flags=lanczos,split[a][b];[a]palettegen=stats_mode=diff[p];[b][p]paletteuse=dither=bayer:bayer_scale=4"));
				} else {
					// A phone holds pictures upright, so the middle of the video is kept.
					c.addAll(List.of("-vf", speed + (what == Make.PHONE ? "crop=ih*9/16:ih,scale=1080:1920:flags=lanczos," : "") + "format=yuv420p", "-map", "0:a:0?"));
					if (slow) {
						c.addAll(List.of("-af", "atempo=0.5"));
					}
					c.addAll(VideoTool.video(VideoTool.encoder(false), 2));
					c.addAll(List.of("-c:a", "aac", "-b:a", "192k", "-map_chapters", "-1", "-movflags", "+faststart"));
				}
				c.add(part.toString());
				VideoTool.run(c, null, 900);
				Files.move(part, out);
				Recorder.tell("Saved " + out.getFileName() + ".");
				refresh();
			} catch (Exception e) {
				FlowClient.LOG.warn("Could not cut {}", v.file, e);
				Recorder.tell("That could not be made.");
			} finally {
				making = false;
				try {
					if (part != null) {
						Files.deleteIfExists(part);
					}
				} catch (IOException ignored) {
					// It is in the folder for temporary files.
				}
			}
		});
	}

	static boolean rename(Video v, String name) {
		String clean = name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "").strip();
		if (clean.isEmpty() || clean.equals(v.name())) {
			return false;
		}
		try {
			Files.move(v.file, Clip.free(v.file.getParent(), clean, ".mp4"));
			refresh();
			return true;
		} catch (IOException e) {
			Recorder.say("That video could not be renamed. Is it open somewhere?");
			return false;
		}
	}

	static void delete(Video v) {
		try {
			Files.deleteIfExists(v.file);
		} catch (IOException e) {
			Recorder.say("That video could not be deleted. Is it open somewhere?");
		}
		refresh();
	}
}
