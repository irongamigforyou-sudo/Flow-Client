package dev.flowza.flow.cosmetics;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;

/** Turns a picture into a cape and a Blockbench model into a hat, wings or something for your back. */
final class Maker {
	/** Texture pixels per pixel of a normal cape, so pictures stay sharp. */
	private static final int SHARP = 8;
	/** What the shop's server accepts for one cosmetic. */
	static final int MAX_SIZE = 180_000;

	private Maker() {
	}

	static Cosmetic.Data read(Path file) throws IOException {
		if (Files.size(file) > 20_000_000) {
			throw new IOException("That file is too big");
		}
		String name = file.getFileName().toString();
		int dot = name.lastIndexOf('.');
		String end = dot < 0 ? "" : name.substring(dot + 1).toLowerCase(java.util.Locale.ROOT);
		String title = (dot < 1 ? name : name.substring(0, dot)).replace('_', ' ').replace('-', ' ').strip();
		Cosmetic.Data data;
		if (end.equals("bbmodel")) {
			try {
				data = model(JsonParser.parseString(Files.readString(file)).getAsJsonObject());
			} catch (RuntimeException e) {
				throw new IOException("That Blockbench file could not be read", e);
			}
		} else {
			BufferedImage picture = ImageIO.read(file.toFile());
			if (picture == null) {
				throw new IOException("Use a PNG or JPG picture, or a .bbmodel file");
			}
			data = cape(picture);
		}
		data.name = title.isEmpty() ? "My cosmetic" : title.substring(0, Math.min(24, title.length()));
		data.price = 300;
		data.rarity = "rare";
		return data;
	}

	private static Cosmetic.Data cape(BufferedImage picture) throws IOException {
		Cosmetic.Data data = new Cosmetic.Data();
		data.type = "cape";
		int w = picture.getWidth();
		int h = picture.getHeight();
		if (w == h * 2 && w >= 64 && w <= 1024 && w % 64 == 0) {
			// Already laid out the way Minecraft lays out capes.
			data.image = png(picture);
			return data;
		}
		BufferedImage out = new BufferedImage(64 * SHARP, 32 * SHARP, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = out.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
		// The middle of the picture, as tall and narrow as a cape.
		int cw = Math.min(w, h * 10 / 16);
		int ch = Math.min(h, w * 16 / 10);
		int cx = (w - cw) / 2;
		int cy = (h - ch) / 2;
		long r = 0;
		long gr = 0;
		long b = 0;
		int count = 0;
		for (int y = cy; y < cy + ch; y += Math.max(1, ch / 40)) {
			for (int x = cx; x < cx + cw; x += Math.max(1, cw / 40)) {
				Color c = new Color(picture.getRGB(x, y));
				r += c.getRed();
				gr += c.getGreen();
				b += c.getBlue();
				count++;
			}
		}
		g.setColor(new Color((int) (r / count * 0.7), (int) (gr / count * 0.7), (int) (b / count * 0.7)));
		g.fillRect(0, 0, 22 * SHARP, 17 * SHARP);
		g.fillRect(22 * SHARP, 0, 24 * SHARP, 22 * SHARP);
		g.drawImage(picture, SHARP, SHARP, 11 * SHARP, 17 * SHARP, cx, cy, cx + cw, cy + ch, null);
		// The elytra wears the same picture.
		g.drawImage(picture, 36 * SHARP, 2 * SHARP, 46 * SHARP, 22 * SHARP, cx, cy, cx + cw, cy + ch, null);
		g.dispose();
		data.image = png(out);
		return data;
	}

	private static String png(BufferedImage image) throws IOException {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		ImageIO.write(image, "png", out);
		if (out.size() * 4 / 3 > MAX_SIZE) {
			// A detailed photo: fewer colors make it several times smaller without being noticeable at this size.
			BufferedImage less = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_ARGB);
			for (int y = 0; y < image.getHeight(); y++) {
				for (int x = 0; x < image.getWidth(); x++) {
					less.setRGB(x, y, image.getRGB(x, y) & 0xFFF0F0F0);
				}
			}
			out.reset();
			ImageIO.write(less, "png", out);
		}
		return Base64.getEncoder().encodeToString(out.toByteArray());
	}

	private static float[] vec(JsonObject o, String key) {
		if (!o.has(key)) {
			return null;
		}
		JsonArray a = o.getAsJsonArray(key);
		return new float[] {a.get(0).getAsFloat(), a.get(1).getAsFloat(), a.get(2).getAsFloat()};
	}

	private static Cosmetic.Data model(JsonObject file) throws IOException {
		JsonArray textures = file.getAsJsonArray("textures");
		if (textures == null || textures.size() != 1) {
			throw new IOException("The model needs exactly one texture");
		}
		String source = textures.get(0).getAsJsonObject().get("source").getAsString();
		if (!source.startsWith("data:image/png;base64,")) {
			throw new IOException("Save the model in Blockbench with its texture inside");
		}
		BufferedImage texture = ImageIO.read(new ByteArrayInputStream(Base64.getDecoder().decode(source.substring(source.indexOf(',') + 1))));
		JsonObject resolution = file.getAsJsonObject("resolution");
		float uw = resolution.get("width").getAsFloat();
		float uh = resolution.get("height").getAsFloat();
		List<Cosmetic.Box> boxes = new ArrayList<>();
		float low = Float.MAX_VALUE;
		for (JsonElement e : file.getAsJsonArray("elements")) {
			JsonObject o = e.getAsJsonObject();
			if (!o.has("from") || o.has("visibility") && !o.get("visibility").getAsBoolean()) {
				continue;
			}
			Cosmetic.Box box = new Cosmetic.Box();
			box.from = vec(o, "from");
			box.to = vec(o, "to");
			box.rotate = vec(o, "rotation");
			box.origin = vec(o, "origin");
			float grow = o.has("inflate") ? o.get("inflate").getAsFloat() : 0;
			for (int i = 0; i < 3; i++) {
				box.from[i] -= grow;
				box.to[i] += grow;
			}
			box.uv = new HashMap<>();
			for (Map.Entry<String, JsonElement> face : o.getAsJsonObject("faces").entrySet()) {
				JsonObject f = face.getValue().getAsJsonObject();
				if (f.has("texture") && !f.get("texture").isJsonNull()) {
					JsonArray uv = f.getAsJsonArray("uv");
					box.uv.put(face.getKey(), new float[] {uv.get(0).getAsFloat() / uw, uv.get(1).getAsFloat() / uh,
						uv.get(2).getAsFloat() / uw, uv.get(3).getAsFloat() / uh});
				}
			}
			low = Math.min(low, box.from[1]);
			boxes.add(box);
		}
		if (boxes.isEmpty() || boxes.size() > 300) {
			throw new IOException("The model needs between 1 and 300 cubes");
		}
		Cosmetic.Data data = new Cosmetic.Data();
		data.type = low >= 22 ? "hat" : "back";
		data.image = png(texture);
		Cosmetic.Part part = new Cosmetic.Part();
		part.boxes = boxes;
		data.parts = List.of(part);
		return data;
	}
}