package dev.flowza.launcher.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import javax.imageio.ImageIO;

/** The skin of whoever is signed in, kept on disk so it is there right away the next time. */
public final class Skin {
	private static final Path WIDE = Settings.HOME.resolve("skin.png");
	private static final Path SLIM = Settings.HOME.resolve("skin-slim.png");

	public final BufferedImage image;
	public final Figure figure;
	/** Whether the arms are three pixels wide instead of four. */
	public final boolean slim;

	private Skin(BufferedImage image, boolean slim) {
		this.image = image;
		this.slim = slim;
		figure = new Figure(image, slim);
	}

	public static Skin load() throws IOException {
		for (Path file : new Path[] {WIDE, SLIM}) {
			if (Files.exists(file)) {
				BufferedImage read = ImageIO.read(file.toFile());
				if (read != null && read.getWidth() == 64 && read.getHeight() == 64) {
					return new Skin(read, file == SLIM);
				}
			}
		}
		try (InputStream in = Skin.class.getResourceAsStream("/skin.png")) {
			return new Skin(ImageIO.read(in), false);
		}
	}

	// ---- the skins you keep ----

	private static final Path KEPT = Settings.HOME.resolve("skins");

	public static List<Path> kept() {
		if (!Files.isDirectory(KEPT)) {
			return List.of();
		}
		try (var files = Files.list(KEPT)) {
			return files.filter(f -> f.toString().endsWith(".png")).sorted().toList();
		} catch (IOException e) {
			return List.of();
		}
	}

	public static String name(Path file) {
		return file.getFileName().toString().replaceFirst("\\.png$", "");
	}

	/** Reads a skin file. The unused strip beside a slim arm is empty, which tells the two shapes apart. */
	public static Skin read(Path file) throws IOException {
		BufferedImage read = ImageIO.read(file.toFile());
		if (read == null || read.getWidth() != 64 || read.getHeight() != 64 && read.getHeight() != 32) {
			throw new IOException("That isn't a Minecraft skin. Skins are 64 by 64 pixels.");
		}
		return new Skin(modern(read), read.getHeight() == 64 && read.getRGB(54, 20) >>> 24 == 0);
	}

	/** Copies a skin file into the launcher's own folder and returns the copy. */
	public static Path keepFile(Path file) throws IOException {
		read(file);
		Files.createDirectories(KEPT);
		Path to = KEPT.resolve(file.getFileName().toString().replaceFirst("(?i)\\.png$", "") + ".png");
		if (!file.toAbsolutePath().equals(to.toAbsolutePath())) {
			Files.copy(file, to, StandardCopyOption.REPLACE_EXISTING);
		}
		return to;
	}

	public static boolean chosen(Path file, Skin now) {
		try {
			BufferedImage other = read(file).image;
			return java.util.Arrays.equals(other.getRGB(0, 0, 64, 64, null, 0, 64), now.image.getRGB(0, 0, 64, 64, null, 0, 64));
		} catch (IOException e) {
			return false;
		}
	}

	/** Makes this the launcher's skin from now on. */
	public Skin use(boolean slim) throws IOException {
		forget();
		Files.createDirectories(WIDE.getParent());
		ImageIO.write(image, "png", (slim ? SLIM : WIDE).toFile());
		return new Skin(image, slim);
	}

	/** Puts it on the Minecraft account this sign-in belongs to. */
	public void upload(String token) throws IOException, InterruptedException {
		String edge = "flow" + System.nanoTime();
		ByteArrayOutputStream body = new ByteArrayOutputStream();
		body.write(("--" + edge + "\r\nContent-Disposition: form-data; name=\"variant\"\r\n\r\n" + (slim ? "slim" : "classic") + "\r\n--" + edge
			+ "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"skin.png\"\r\nContent-Type: image/png\r\n\r\n").getBytes(StandardCharsets.UTF_8));
		ImageIO.write(image, "png", body);
		body.write(("\r\n--" + edge + "--\r\n").getBytes(StandardCharsets.UTF_8));
		HttpResponse<String> r = Net.raw(HttpRequest.newBuilder(URI.create("https://api.minecraftservices.com/minecraft/profile/skins"))
			.header("Authorization", "Bearer " + token).header("Content-Type", "multipart/form-data; boundary=" + edge)
			.POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray())));
		if (r.statusCode() / 100 != 2) {
			throw new IOException("Minecraft didn't take the skin (" + r.statusCode() + ").");
		}
	}

	static void forget() throws IOException {
		Files.deleteIfExists(WIDE);
		Files.deleteIfExists(SLIM);
	}

	/** Takes the skin from Minecraft's profile answer. Playing works without it, so problems are only noted. */
	static void keep(JsonObject profile) throws InterruptedException {
		if (!profile.has("skins")) {
			return;
		}
		for (JsonElement e : profile.getAsJsonArray("skins")) {
			JsonObject skin = e.getAsJsonObject();
			if (!"ACTIVE".equals(Modrinth.text(skin, "state"))) {
				continue;
			}
			try {
				URI url = URI.create(Modrinth.text(skin, "url").replaceFirst("^http:", "https:"));
				if (!"textures.minecraft.net".equals(url.getHost())) {
					return;
				}
				try (InputStream in = Net.HTTP.send(HttpRequest.newBuilder(url).build(), HttpResponse.BodyHandlers.ofInputStream()).body()) {
					BufferedImage read = ImageIO.read(in);
					if (read != null && read.getWidth() == 64) {
						forget();
						Files.createDirectories(WIDE.getParent());
						ImageIO.write(modern(read), "png", ("SLIM".equalsIgnoreCase(Modrinth.text(skin, "variant")) ? SLIM : WIDE).toFile());
					}
				}
			} catch (IOException | RuntimeException x) {
				System.err.println("Could not fetch the skin: " + x);
			}
			return;
		}
	}

	/** Skins from before 2014 are half as tall and use one arm and leg for both sides. */
	private static BufferedImage modern(BufferedImage old) {
		BufferedImage out = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = out.createGraphics();
		g.drawImage(old, 0, 0, null);
		if (old.getHeight() == 32) {
			g.drawImage(old.getSubimage(0, 16, 16, 16), 16, 48, null);
			g.drawImage(old.getSubimage(40, 16, 16, 16), 32, 48, null);
		}
		g.dispose();
		return out;
	}

	/** The front of the head, each skin pixel this many pixels wide. */
	public int[] face(int unit) {
		int[] out = new int[64 * unit * unit];
		for (int y = 0; y < 8 * unit; y++) {
			for (int x = 0; x < 8 * unit; x++) {
				int over = image.getRGB(40 + x / unit, 8 + y / unit);
				out[y * 8 * unit + x] = 0xFF000000 | (over >>> 24 > 100 ? over : image.getRGB(8 + x / unit, 8 + y / unit));
			}
		}
		return out;
	}
}
