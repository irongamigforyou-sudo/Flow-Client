import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;

/**
 * Draws the cosmetics that come with Flow and writes them to the mod. Run it again after changing one:
 * java art/Cosmetics.java mod/src/main/resources/assets/flow/cosmetics.json
 *
 * Sizes are Blockbench's: the player faces -z, the body is y 12 to 24 and the head y 24 to 32, 4 to each side. Skins
 * have an outer layer half a unit around the head and a quarter around the body, so whatever goes around those has to
 * be further out than 4.5 and 2.25.
 */
public class Cosmetics {
	static final List<String> OUT = new ArrayList<>();

	public static void main(String[] args) throws Exception {
		Capes.all();
		hats();
		faces();
		wings();
		backs();
		auras();
		Pets.all();
		seasons();
		Files.writeString(Path.of(args[0]), "{\n" + String.join(",\n", OUT) + "\n}\n");
		System.out.println(OUT.size() + " cosmetics, " + Files.size(Path.of(args[0])) / 1024 + " KB");
	}

	static final String[] RARITY = {"common", "rare", "epic", "legendary"};
	static final int[] PRICE = {150, 400, 900, 2000};

	/** Set while drawing things that are only sold at one time of the year. */
	static String season = "";

	static void add(String id, String name, String type, int tier, String rest) {
		String when = season.isEmpty() ? "" : "\"season\":\"" + season + "\",";
		OUT.add(String.format("\"%s\":{\"name\":\"%s\",\"type\":\"%s\",\"rarity\":\"%s\",\"price\":%d,%s%s}", id, name, type, RARITY[tier], PRICE[tier], when, rest));
	}

	static String png(BufferedImage image) throws Exception {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		ImageIO.write(image, "png", out);
		return Base64.getEncoder().encodeToString(out.toByteArray());
	}

	static int mix(int a, int b, double s) {
		s = Math.clamp(s, 0, 1);
		int r = (int) Math.round((a >> 16 & 255) * (1 - s) + (b >> 16 & 255) * s);
		int g = (int) Math.round((a >> 8 & 255) * (1 - s) + (b >> 8 & 255) * s);
		int l = (int) Math.round((a & 255) * (1 - s) + (b & 255) * s);
		return r << 16 | g << 8 | l;
	}

	static int ramp(double s, int... colors) {
		s = Math.clamp(s, 0, 0.9999) * (colors.length - 1);
		return mix(colors[(int) s], colors[(int) s + 1], s - (int) s);
	}

	/** A few steps lighter or darker, the way pixel artists do it: shadows go cooler and richer, light goes warmer. */
	static int tone(int color, double level) {
		float[] hsb = Color.RGBtoHSB(color >> 16 & 255, color >> 8 & 255, color & 255, null);
		if (level >= 0) {
			return mix(color, 0xFFF8E4, Math.min(0.75, level * 0.17));
		}
		double hue = hsb[0];
		double toward = 0.69 - hue;
		toward -= Math.rint(toward);
		hue += Math.clamp(toward, -0.02, 0.02) * -level;
		return Color.HSBtoRGB((float) hue, (float) Math.clamp(hsb[1] * (1 - level * 0.09), 0, 1), (float) Math.max(0.03, hsb[2] * Math.max(0.2, 1 + level * 0.17))) & 0xFFFFFF;
	}

	// ---- models ----

	static String n(double v) {
		return v == Math.rint(v) ? Long.toString((long) v) : String.format(Locale.ROOT, "%.3f", v).replaceAll("0+$", "").replaceAll("\\.$", "");
	}

	static String v(double... a) {
		StringBuilder s = new StringBuilder("[");
		for (double d : a) {
			s.append(s.length() > 1 ? "," : "").append(n(d));
		}
		return s.append("]").toString();
	}

	/** What the next boxes are made of, which decides how their faces are painted. */
	static String mat = "cloth";

	/** The boxes of the model that is being made. */
	static final List<Shade.Cube> cubes = new ArrayList<>();

	/** The faces painted for that model and where the next one goes. */
	static final int WIDE = 512;
	private static BufferedImage atlas = new BufferedImage(WIDE, 4096, BufferedImage.TYPE_INT_ARGB);
	private static final Map<String, int[]> painted = new HashMap<>();
	private static int atX;
	private static int atY;
	private static int row;

	/** Puts a picture on the sheet, with its border repeated around it so that no other face shines through. */
	static int[] keep(BufferedImage face) {
		int w = face.getWidth();
		int h = face.getHeight();
		int[] rgb = face.getRGB(0, 0, w, h, null, 0, w);
		return painted.computeIfAbsent(w + "," + Arrays.toString(rgb), k -> {
			if (atX + w + 2 > WIDE) {
				atX = 0;
				atY += row;
				row = 0;
			}
			for (int y = -1; y <= h; y++) {
				for (int x = -1; x <= w; x++) {
					atlas.setRGB(atX + 1 + x, atY + 1 + y, rgb[Math.clamp(y, 0, h - 1) * w + Math.clamp(x, 0, w - 1)]);
				}
			}
			int[] at = {atX + 1, atY + 1, w, h};
			atX += w + 2;
			row = Math.max(row, h + 2);
			return at;
		});
	}

	private static final String[] NAMES = {"north", "east", "south", "west", "up", "down"};

	/** Paints every box of the model, and fills in the real shares of the finished picture. */
	static String finish(String parts, String type) throws Exception {
		List<Shade.Cube> under = new ArrayList<>();
		if (type.equals("hat") || type.equals("face")) {
			under.add(new Shade.Cube(new double[] {-4, 24, -4}, new double[] {4, 32, 4}));
		} else if (type.equals("back")) {
			under.add(new Shade.Cube(new double[] {-4, 12, -2}, new double[] {4, 24, 2}));
		}
		cubes.forEach(Shade.Cube::ready);
		record Face(int cube, int side, BufferedImage picture) {
		}
		List<Face> faces = new ArrayList<>();
		for (int i = 0; i < cubes.size(); i++) {
			for (int f = 0; f < 6; f++) {
				BufferedImage p = Shade.face(cubes, cubes.get(i), f, under);
				if (p != null) {
					faces.add(new Face(i, f, p));
				}
			}
		}
		// The tallest first, which leaves the fewest gaps.
		Map<Integer, int[][]> places = new HashMap<>();
		faces.stream().sorted((a, b) -> b.picture.getHeight() - a.picture.getHeight()).forEach(f ->
			places.computeIfAbsent(f.cube, k -> new int[6][])[f.side] = keep(f.picture));
		String filled = Pattern.compile("#(\\d+)#").matcher(parts).replaceAll(r -> {
			int[][] of = places.getOrDefault(Integer.parseInt(r.group(1)), new int[6][]);
			StringBuilder uv = new StringBuilder();
			for (int f = 0; f < 6; f++) {
				if (of[f] != null) {
					uv.append(uv.isEmpty() ? "" : ",").append('"').append(NAMES[f]).append("\":[@").append(of[f][0]).append(',').append(of[f][1]).append(',')
						.append(of[f][0] + of[f][2]).append(',').append(of[f][1] + of[f][3]).append("@]");
				}
			}
			return uv.toString();
		});
		int high = Math.max(1, atY + row);
		Matcher m = Pattern.compile("@(-?\\d+),(\\d+),(-?\\d+),(\\d+)@").matcher(filled);
		String done = m.replaceAll(r -> share(r.group(1), WIDE) + "," + share(r.group(2), high) + "," + share(r.group(3), WIDE) + "," + share(r.group(4), high));
		String image = png(atlas.getSubimage(0, 0, WIDE, high));
		atlas = new BufferedImage(WIDE, 4096, BufferedImage.TYPE_INT_ARGB);
		painted.clear();
		cubes.clear();
		atX = atY = row = 0;
		return "\"image\":\"" + image + "\"," + done;
	}

	static String share(String pixels, int of) {
		return String.format(Locale.ROOT, "%.6f", Integer.parseInt(pixels) / (double) of).replaceAll("0+$", "").replaceAll("\\.$", "");
	}

	static Boxes b() {
		return new Boxes();
	}

	static void model(String id, String name, String type, int tier, String... parts) throws Exception {
		add(id, name, type, tier, finish("\"parts\":[" + String.join(",", parts) + "]", type));
	}

	static final String LEFT_RIGHT = "\"mirror\":true";

	/** A point turned around another one, as seen from behind. */
	private static double[] spin(double x, double y, double by, double ox, double oy) {
		double a = Math.toRadians(by);
		return new double[] {ox + (x - ox) * Math.cos(a) - (y - oy) * Math.sin(a), oy + (x - ox) * Math.sin(a) + (y - oy) * Math.cos(a)};
	}

	/** A round frame around a lens, seen from the front. */
	private static Boxes hoop(Boxes b, double cx, double cy, double r, double thick, double z, double deep, int color) {
		int n = 12;
		for (int i = 0; i < n; i++) {
			double a0 = i * 2 * Math.PI / n;
			double a1 = (i + 1) * 2 * Math.PI / n;
			b.bone(cx + Math.cos(a0) * r, cy + Math.sin(a0) * r, cx + Math.cos(a1) * r, cy + Math.sin(a1) * r, thick, z, deep, color);
		}
		return b;
	}

	/** A heart out of small steps, middle at the given place. */
	private static Boxes heart(Boxes b, double cx, double cy, double size, double z0, double z1, int color) {
		double[][] rows = {{0, 0.35}, {0, 0.95}, {0, 1.55}, {0, 2.1}, {0, 2.5}, {0, 2.7}, {0, 2.7}, {0.35, 2.45}, {0.8, 2}};
		for (int i = 0; i < rows.length; i++) {
			double y0 = cy + (i - 4.5) * 0.55 * size;
			double y1 = y0 + 0.55 * size;
			double in = rows[i][0] * size;
			double half = rows[i][1] * size;
			if (in == 0) {
				b.box(cx - half, y0, z0, cx + half, y1, z1, color);
			} else {
				b.box(cx - half, y0, z0, cx - in, y1, z1, color).box(cx + in, y0, z0, cx + half, y1, z1, color);
			}
		}
		return b;
	}

	// ---- hats ----

	/** A metal band with a line along both edges. The top line may have points standing on it. */
	private static Boxes band(Boxes b, int color, int light) {
		mat = "metal";
		for (int i = 0; i < 4; i++) {
			b.turn(0, i * 90, 0, 0, 30, 0);
			b.box(-4.85, 30.3, -4.85, 4.35, 32, -4.35, color);
			b.box(-5.05, 30, -5.05, 4.55, 30.4, -4.55, light).box(-5.05, 31.9, -5.05, 4.55, 32.3, -4.55, light);
		}
		return b;
	}

	private static void topHat(String id, String name, int tier, int color, int ribbon, boolean star) throws Exception {
		mat = "cloth";
		Boxes b = b().round(7, 31.7, 32.65, 6, color).round(7.25, 32, 32.35, 6, tone(color, 1.5));
		b.round(4.2, 32.65, 36, 3, color).round(4.3, 36, 38.2, 3, color).round(4.45, 38.2, 39.4, 3, color).round(4.6, 39.1, 39.35, 3, tone(color, 1.5));
		b.as("smooth").round(4.4, 32.65, 34.3, 3, ribbon).round(4.5, 32.65, 32.85, 3, tone(ribbon, 1.4)).round(4.5, 34.1, 34.3, 3, tone(ribbon, 1.4));
		// The bow on the side.
		b.box(4.3, 33.1, -0.45, 5, 33.95, 0.45, tone(ribbon, 1)).box(4.35, 32.9, -1.7, 4.8, 34.15, -0.45, ribbon).box(4.35, 32.9, 0.45, 4.8, 34.15, 1.7, ribbon);
		if (star) {
			b.as("smooth").glow();
			for (int i = 0; i < 4; i++) {
				b.turn(0, 0, i * 45, 0, 36.6, 0).box(-0.22, 36.6 - (i % 2 == 0 ? 1.5 : 0.9), -4.75, 0.22, 36.6 + (i % 2 == 0 ? 1.5 : 0.9), -4.2 - i * 0.02, 0xFFF1B8);
			}
			b.plain().as("metal").round(4.65, 38.6, 39.1, 3, 0xF5BE41);
		}
		model(id, name, "hat", tier, b.part(""));
	}

	static void hats() throws Exception {
		int gold = 0xF2B632;
		Boxes crown = band(b(), gold, 0xFFD467);
		for (int i = 0; i < 4; i++) {
			crown.turn(0, i * 90, 0, 0, 30, 0);
			for (double p : new double[] {-4.55, -1.55, 1.45}) {
				double x = p + 0.05;
				double tall = p == -4.55 ? 0.5 : 0;
				crown.as("metal").box(x - 0.45, 32.3, -4.85, x + 1.45, 32.9, -4.35, gold).box(x - 0.15, 32.9, -4.85, x + 1.15, 33.6 + tall, -4.35, gold)
					.box(x + 0.15, 33.6 + tall, -4.8, x + 0.85, 34.3 + tall, -4.4, 0xFFD467).as("smooth").box(x + 0.1, 34.3 + tall, -5, x + 0.9, 35 + tall, -4.2, 0xFFF6E6);
			}
			crown.as("metal").box(-0.95, 30.5, -5.05, 0.95, 31.8, -4.8, 0xC98B1F).as("gem").box(-0.65, 30.7, -5.25, 0.65, 31.6, -5, 0xE23A4E);
			for (int s = -1; s < 2; s += 2) {
				crown.as("metal").box(s * 2.8 - 0.65, 30.6, -5.02, s * 2.8 + 0.65, 31.7, -4.8, 0xC98B1F).as("gem").box(s * 2.8 - 0.42, 30.8, -5.18, s * 2.8 + 0.42, 31.5, -5, 0x3C8CF0);
			}
		}
		crown.plain().as("cloth").box(-4.6, 32.25, -4.6, 4.6, 32.7, 4.6, 0x8F1B32).hug(4.3, 0.6, 32.7, 33, 0xA3203A).hug(3.7, 0.8, 33, 33.6, 0xB32640).hug(2.6, 0.8, 33.6, 34, 0xC02C48);
		model("crown", "Crown", "hat", 3, crown.part(""));

		mat = "smooth";
		Boxes halo = b();
		for (int i = 0; i < 16; i++) {
			halo.turn(0, i * 22.5, 0, 0, 35, 0).glow().box(-0.95, 34.75, -4.8, 0.95, 35.35, -4, 0xFFDF7A).box(-0.88, 35.3, -4.6, 0.88, 35.55, -4.2, 0xFFF9DC);
		}
		model("halo", "Halo", "hat", 2, halo.part("\"move\":\"bob\",\"angle\":0.4"));

		topHat("top-hat", "Top hat", 1, 0x292B32, 0xB4283C, false);

		mat = "smooth";
		int[] party = {0xF2507B, 0xFFD447, 0x41B7F0, 0x6FDB73};
		Boxes cone = b().round(4.3, 32.05, 32.75, 3, 0xFFFFFF).ink((x, y, z, c) -> {
			double way = Shade.floorMod(Math.atan2(z, x) / Math.PI * 2 + y * 0.62, 4);
			return Shade.floorMod(way, 1) < 0.14 ? 0xFFFFFF : party[(int) way];
		}).tower(3.8, 0.4, 32.4, 40.4, 0, 14, 3, 0xF2507B).plain().as("fur").ball(0, 40.7, 0, 1.35, 6, 0xFFF0A8);
		model("party-hat", "Party hat", "hat", 0, cone.part(""));

		mat = "cloth";
		Shade.Paint night = (x, y, z, c) -> Shade.noise(x * 1.5 + 9, y * 1.5, z * 1.5) > 0.83 ? 0xFFD85A : c;
		Boxes witch = b().round(7.7, 31.7, 32.6, 6, 0x3B2A57).round(7.95, 31.95, 32.35, 6, 0x5B438A);
		for (int i = 0; i < 13; i++) {
			double t = i / 12.0;
			double r = 4.35 * Math.pow(1 - t, 0.85) + 0.45;
			witch.ink(night).round(Math.pow(t, 2.4) * 2.2, Math.pow(t, 2) * 2.6, r, r, 32.6 + i * 0.8, 33.4 + i * 0.8, 3, mix(0x4A3570, 0x5C458C, t));
		}
		witch.plain().as("leather").round(4.62, 32.6, 34, 3, 0xE58A2E).round(4.72, 32.6, 32.8, 3, 0xB9651A).round(4.72, 33.8, 34, 3, 0xB9651A)
			.as("metal").box(-1.3, 32.55, -5.1, 1.3, 34.1, -4.5, 0xFFD85A).as("leather").box(-0.8, 32.95, -5.16, 0.8, 33.7, -5, 0x6B3A12).as("metal").box(-0.15, 33.1, -5.3, 0.95, 33.4, -5.1, 0xFFE58A);
		model("witch-hat", "Witch hat", "hat", 1, witch.part(""));

		mat = "fur";
		Boxes ears = b().turn(0, 0, -8, 3, 32, 0);
		for (int i = 0; i < 9; i++) {
			double half = 1.85 * Math.pow(1 - i / 9.0, 0.75) + 0.12;
			double x = 2.9 + i * 0.07;
			ears.box(x - half, 31.7 + i * 0.52, -0.75, x + half, 32.22 + i * 0.52, 0.55 - i * 0.05, i > 6 ? 0x4A4D57 : 0x3A3D45);
			if (i > 0 && i < 7) {
				ears.box(x - half * 0.58, 31.7 + i * 0.52, -0.95, x + half * 0.58, 32.22 + i * 0.52, -0.7, mix(0xE8809C, 0xF9B4C6, i / 7.0));
			}
		}
		// A tuft of light hair at the inner corner.
		ears.box(1.5, 32.4, -1.05, 1.9, 33.6, -0.7, 0xE9E4E0).box(1.9, 32.4, -1.1, 2.2, 33.1, -0.7, 0xE9E4E0);
		model("cat-ears", "Cat ears", "hat", 1, ears.part(LEFT_RIGHT));

		mat = "fur";
		Boxes bunny = b().turn(-6, 0, -10, 2, 32, 0);
		double[] shape = {0.9, 1.1, 1.25, 1.35, 1.4, 1.4, 1.35, 1.3, 1.2, 1.05, 0.8, 0.45};
		for (int i = 0; i < shape.length; i++) {
			bunny.box(2 - shape[i], 31.7 + i * 0.75, -0.6, 2 + shape[i], 32.45 + i * 0.75, 0.6, 0xF7F3F0);
			if (i > 0 && i < 10) {
				bunny.box(2 - shape[i] * 0.55, 31.7 + i * 0.75, -0.8, 2 + shape[i] * 0.55, 32.45 + i * 0.75, -0.55, mix(0xF090AC, 0xFBC3D2, i / 10.0));
			}
		}
		model("bunny-ears", "Bunny ears", "hat", 1, bunny.part(LEFT_RIGHT));

		double[][] arch = {{5.45, 29.4}, {5.5, 31.6}, {4.75, 33.15}, {2.7, 33.9}, {0, 34.05}};
		Boxes phones = b().as("smooth").rod(arch, 0.7, 0.7, 0, 2, 0x2B2D33).as("leather").bone(4.35, 33, 2.6, 33.5, 0.55, 0, 1.6, 0x3C3F48).bone(2.6, 33.5, 0, 33.62, 0.55, 0, 1.6, 0x3C3F48)
			.as("smooth").glow().bone(5.86, 30, 5.9, 31.5, 0.12, 0, 0.5, 0x59A0FF).dull();
		phones.turn(0, 0, -90, 4.8, 27.6, 0).as("leather").round(4.8, 0, 2.3, 2.3, 27.6, 28.45, 3, 0x1E1F24).as("smooth").round(4.8, 0, 2.15, 2.15, 28.45, 29.3, 3, 0x33363F)
			.round(4.8, 0, 1.7, 1.7, 29.3, 29.6, 3, 0x2B2D33).glow().round(4.8, 0, 1.25, 1.25, 29.6, 29.75, 2, 0x3F8BFF).dull().as("metal").round(4.8, 0, 0.75, 0.75, 29.75, 29.9, 2, 0xC9D3DE);
		model("headphones", "Headphones", "hat", 1, phones.part(LEFT_RIGHT));

		mat = "knit";
		Shade.Paint zigzag = (x, y, z, c) -> {
			double around = Math.abs(x) > Math.abs(z) ? z : x;
			double up = y - 32.2 + Math.abs(Shade.floorMod(around, 2) - 1) * 0.7;
			return up > 0 && up < 0.75 ? 0xF3EFE6 : up > 1.1 && up < 1.45 ? 0xF2B84B : c;
		};
		Boxes beanie = b().hug(5, 0.35, 28.9, 31.2, 0xF3EFE6).hug(5.08, 0.4, 29.1, 29.4, 0xDCD6CA).ink(zigzag).hug(4.9, 0.35, 31.2, 33.2, 0x2E9E8F).hug(4.4, 0.7, 33.2, 34, 0x2E9E8F)
			.hug(3.6, 0.9, 34, 34.6, 0x2E9E8F).hug(2.5, 0.8, 34.6, 35, 0x2E9E8F).plain().as("fur").ball(0, 36.3, 0, 1.75, 7, 0xF7F3EA);
		model("beanie", "Beanie", "hat", 0, beanie.part(""));

		mat = "leather";
		int hide = 0x9A683D;
		Boxes cowboy = b().round(0, 0, 5.8, 8.2, 31.7, 32.6, 5, 0x8A5A33).round(0, 0, 5.9, 8.4, 31.95, 32.3, 5, 0x6B4326).hug(4.15, 0.8, 32.6, 35, hide)
			.round(1.95, 0.25, 1.95, 3.8, 35, 36.1, 3, hide).round(-1.95, 0.25, 1.95, 3.8, 35, 36.1, 3, hide).round(1.95, 0.5, 1.5, 3.1, 36.1, 36.7, 3, tone(hide, 0.7)).round(-1.95, 0.5, 1.5, 3.1, 36.1, 36.7, 3, tone(hide, 0.7))
			.hug(4.35, 0.8, 32.6, 33.7, 0x43291A);
		cowboy.as("metal").box(-0.9, 32.65, -4.65, 0.9, 33.65, -4.3, 0xD9DEE6).box(-0.45, 32.9, -4.78, 0.45, 33.4, -4.6, 0xF5C451);
		for (int s = -1; s < 2; s += 2) {
			cowboy.box(s * 2.4 - 0.3, 32.9, -4.5, s * 2.4 + 0.3, 33.4, -4.3, 0xD9DEE6);
		}
		Boxes curl = b().as("leather").turn(0, 0, 30, 4.7, 32.1, 0).box(4.6, 31.7, -5.9, 5.8, 32.6, 5.9, 0x8A5A33).box(5.8, 31.72, -5, 6.9, 32.58, 5, 0x8A5A33).box(6.9, 31.75, -3.6, 7.6, 32.55, 3.6, 0x8A5A33)
			.box(5.8, 31.9, -5.15, 7, 32.35, 5.15, 0x6B4326).box(6.9, 31.9, -3.8, 7.75, 32.35, 3.8, 0x6B4326);
		model("cowboy-hat", "Cowboy hat", "hat", 1, cowboy.part(""), curl.part(LEFT_RIGHT));

		double[][] spots = {{-3.4, 33.4, -5.9, 1.35}, {2.7, 32.8, -6.4, 1.1}, {6.5, 33, -1.4, 1.35}, {5.4, 34.6, 2.4, 1}, {-6.6, 32.9, 1.6, 1.4}, {-5.2, 35, -1.8, 1}, {0.4, 33.3, 6.5, 1.4}, {-3.6, 32.7, 5.8, 0.9},
			{-1.8, 36.4, -2.6, 1.25}, {2.6, 36.3, -1.5, 0.95}, {0.6, 36.9, 1.8, 1.2}, {-0.2, 34.9, -5, 0.8}, {4, 35.2, -3.6, 0.8}, {5, 32.5, 5, 0.9}};
		Shade.Paint dots = (x, y, z, c) -> {
			for (double[] p : spots) {
				double d = Math.hypot(Math.hypot(x - p[0], y - p[1]), z - p[2]);
				if (d < p[3]) {
					return d > p[3] - 0.25 ? 0xF1D9CB : 0xFFF9F0;
				}
			}
			return c;
		};
		mat = "smooth";
		Boxes cap = b().ink(dots).round(6.7, 31, 31.6, 5, 0xC22F33).round(7, 31.6, 32.9, 5, 0xD43838).round(6.8, 32.9, 34, 5, 0xD93C3C).round(6.2, 34, 34.9, 5, 0xDE4242).round(5.2, 34.9, 35.7, 4, 0xE34848)
			.round(3.9, 35.7, 36.3, 3, 0xE64D4D).round(2.3, 36.3, 36.7, 2, 0xE95353)
			.ink((x, y, z, c) -> Shade.floorMod(Math.atan2(z, x) * 7, 1) < 0.35 ? 0xC9AE92 : 0xF2E3CF).round(6.6, 30.65, 31, 6, 0xF2E3CF);
		model("mushroom-cap", "Mushroom cap", "hat", 1, cap.part(""));

		mat = "cloth";
		Shade.Paint four = (x, y, z, c) -> Math.abs(x) < 0.13 || Math.abs(z) < 0.13 ? 0xF4F5F7 : x < 0 ? z < 0 ? 0xE5484D : 0xFFCC3D : z < 0 ? 0x3F7BFF : 0x46B96A;
		Boxes cap4 = b().ink(four).hug(4.95, 0.4, 30, 31.5, 0xE5484D).hug(4.88, 0.34, 31.5, 32.9, 0xE5484D).hug(4.3, 0.8, 32.9, 33.7, 0xE5484D).hug(3.4, 0.9, 33.7, 34.3, 0xE5484D).hug(2, 0.7, 34.3, 34.6, 0xE5484D).ink(null)
			.hug(5.05, 0.4, 30, 30.35, 0x2F3B66).round(0, -4.7, 4.3, 3.9, 30, 30.6, 4, 0x3F7BFF).round(0, -4.7, 4.42, 4.05, 30.18, 30.42, 4, 0xF4F5F7)
			.as("metal").round(0.9, 34.6, 34.85, 1, 0xF4F5F7).round(0.3, 34.85, 36.2, 1, 0x7A808C);
		Boxes blades = b().as("smooth").turn(16, 0, 0, 0, 36.3, 0).box(0.5, 36.2, -0.75, 4.4, 36.42, 0.75, 0x3F7BFF).box(4.4, 36.2, -0.5, 5.1, 36.42, 0.5, 0xF4F5F7)
			.turn(-16, 0, 0, 0, 36.3, 0).box(-4.4, 36.2, -0.75, -0.5, 36.42, 0.75, 0xE5484D).box(-5.1, 36.2, -0.5, -4.4, 36.42, 0.5, 0xF4F5F7).plain().as("metal").ball(0, 36.4, 0, 0.75, 4, 0xFFD85A);
		model("propeller-cap", "Propeller cap", "hat", 2, cap4.part(""), blades.part("\"move\":\"spin\",\"speed\":4"));

		mat = "wood";
		double[][] curve = {{2.4, 31.2}, {3.6, 32.1}, {4.8, 32.9}, {5.7, 33.9}, {6.2, 35.1}, {6.2, 36.3}, {5.7, 37.4}, {5, 38.2}};
		Boxes horns = b();
		for (int i = 0; i + 1 < curve.length; i++) {
			double thick = 2.5 - i * 0.33;
			horns.bone(curve[i][0], curve[i][1], curve[i + 1][0], curve[i + 1][1], thick, 0, thick, mix(0x5E1420, 0xE05A56, i / 6.0));
			double mx = (curve[i][0] + curve[i + 1][0]) / 2;
			double my = (curve[i][1] + curve[i + 1][1]) / 2;
			double far = Math.hypot(curve[i + 1][0] - curve[i][0], curve[i + 1][1] - curve[i][1]);
			double ux = (curve[i + 1][0] - curve[i][0]) / far * 0.14;
			double uy = (curve[i + 1][1] - curve[i][1]) / far * 0.14;
			horns.bone(mx - ux, my - uy, mx + ux, my + uy, thick + 0.24, 0, thick + 0.24, mix(0x3F0D17, 0xB23F40, i / 6.0));
		}
		model("horns", "Horns", "hat", 2, horns.part(LEFT_RIGHT));

		mat = "straw";
		Boxes straw = b().round(8.3, 31.75, 32.35, 6, 0xE2BE6A).round(7.2, 32.35, 32.6, 6, 0xE8C674).round(4.7, 32.6, 34.2, 3, 0xEBCB7C).round(4.4, 34.2, 34.9, 3, 0xEBCB7C).round(3.6, 34.9, 35.4, 3, 0xEBCB7C).round(2.2, 35.4, 35.65, 2, 0xEBCB7C)
			.as("cloth").round(4.88, 32.6, 33.7, 3, 0xC8372F).round(4.96, 32.6, 32.75, 3, 0xF0E6D2).round(4.96, 33.55, 33.7, 3, 0xF0E6D2)
			.box(-0.55, 32.7, 4.7, 0.55, 33.6, 5.3, 0xDD4A40).turn(0, 14, 0, 0, 33, 4.8).box(-0.3, 32.62, 5, 0.7, 32.8, 8.1, 0xC8372F).turn(0, -20, 0, 0, 33, 4.8).box(-0.7, 32.6, 5, 0.3, 32.78, 7.6, 0xB52F28);
		model("straw-hat", "Straw hat", "hat", 0, straw.part(""));
	}

	// ---- things for the face ----

	static void faces() throws Exception {
		mat = "smooth";
		Shade.Paint dusk = (x, y, z, c) -> {
			double way = Math.abs(x) * 0.8 + y;
			double line = Shade.floorMod(way, 3.1);
			return z > -4.8 ? c : line < 0.42 ? 0x9FB3C8 : line > 0.62 && line < 0.8 ? 0x6D7F94 : ramp((28.6 - y) / 2.2, 0x15171D, 0x2A3140, 0x4D5668);
		};
		int shell = 0x24262D;
		model("sunglasses", "Sunglasses", "face", 0, b().ink(dusk).box(0.75, 26.7, -4.95, 3.9, 28.4, -4.6, shell).ink(null).box(0.35, 28.3, -5.1, 4.75, 28.85, -4.55, shell).box(0.45, 26.9, -5.05, 0.8, 28.4, -4.55, shell)
			.box(3.85, 26.9, -5.05, 4.3, 28.4, -4.55, shell).box(0.75, 26.4, -5.05, 3.9, 26.75, -4.55, shell).box(0, 27.9, -5.05, 0.5, 28.35, -4.55, shell)
			.box(4.55, 28.2, -5, 4.77, 28.8, 0.8, shell).box(4.55, 27.2, 0.4, 4.77, 28.3, 1, shell).as("metal").box(4.35, 28.4, -5.15, 4.65, 28.65, -5.05, 0xD9DEE6).part(LEFT_RIGHT));

		int ink = 0x101116;
		mat = "smooth";
		Boxes pixel = b().box(-5, 28, -5, 5, 28.85, -4.55, ink).box(-4, 27, -5, 0, 28, -4.55, ink).box(1, 27, -5, 5, 28, -4.55, ink).box(-3, 26, -5, -1, 27, -4.55, ink).box(2, 26, -5, 4, 27, -4.55, ink);
		for (double x : new double[] {-3.5, 1.5}) {
			pixel.box(x, 27.5, -5.08, x + 0.5, 28, -4.95, 0xFFFFFF).box(x + 0.5, 27, -5.08, x + 1, 27.5, -4.95, 0xFFFFFF).box(x + 1, 26.5, -5.08, x + 1.5, 27, -4.95, 0xFFFFFF)
				.box(x + 1, 27.5, -5.08, x + 1.5, 28, -4.95, 0xC9CED6).box(x + 1.5, 27, -5.08, x + 2, 27.5, -4.95, 0xC9CED6);
		}
		pixel.box(4.55, 28.05, -4.9, 4.77, 28.8, 1, ink).box(-4.77, 28.05, -4.9, -4.55, 28.8, 1, ink);
		model("pixel-shades", "Pixel shades", "face", 2, pixel.part(""));

		mat = "metal";
		int brass = 0xE0AC45;
		Boxes monocle = hoop(b(), 2.1, 27.3, 1.55, 0.42, -4.8, 0.5, brass).as("smooth").turn(0, 0, 45, 2.1, 27.3, 0).box(1.95, 26.7, -4.75, 2.15, 27.9, -4.7, 0xEAF6FF).box(2.35, 27, -4.75, 2.45, 27.6, -4.7, 0xEAF6FF).plain().as("metal");
		double[][] chain = {{3.55, 26.7}, {4.05, 26}, {4.3, 25.3}, {4.35, 24.6}, {4.15, 24}};
		for (int i = 0; i + 1 < chain.length; i++) {
			monocle.bone(chain[i][0], chain[i][1], chain[i + 1][0], chain[i + 1][1], i % 2 == 0 ? 0.3 : 0.16, -4.75, i % 2 == 0 ? 0.16 : 0.3, brass);
		}
		monocle.box(3.5, 27, -4.95, 3.9, 27.45, -4.6, 0xFFD988);
		model("monocle", "Monocle", "face", 1, monocle.part(""));

		int wire = 0x3A3D45;
		Boxes round = hoop(b(), 2.2, 27.4, 1.5, 0.3, -4.8, 0.4, wire).as("smooth").turn(0, 0, 45, 2.2, 27.4, 0).box(2.1, 27, -4.75, 2.25, 27.9, -4.7, 0xF2FAFF).box(2.4, 27.2, -4.75, 2.5, 27.7, -4.7, 0xF2FAFF).plain().as("metal")
			.bone(0, 27.95, 0.75, 27.8, 0.28, -4.8, 0.35, wire).box(3.7, 27.75, -4.95, 4.85, 28.05, -4.65, wire).box(4.55, 27.75, -4.9, 4.77, 28.05, 0.8, wire).box(4.55, 26.9, 0.5, 4.77, 27.8, 0.85, 0x6B4A35);
		model("round-glasses", "Round glasses", "face", 0, round.part(LEFT_RIGHT));

		mat = "cloth";
		Shade.Paint paisley = (x, y, z, c) -> {
			double around = Math.abs(x) > 4.6 ? z : x;
			double hem = Math.min(Math.abs(y - 26.75), Math.abs(y - 24.6));
			if (hem < 0.09) {
				return 0xF7E9E4;
			}
			double gx = Shade.floorMod(around + (Math.floorMod((int) Math.floor(y * 0.8), 2) * 1.1), 2.2) - 1.1;
			double gy = Shade.floorMod(y, 1.25) - 0.62;
			double d = Math.hypot(gx, gy * 1.2);
			return d < 0.17 || d > 0.36 && d < 0.5 ? 0xF7E9E4 : c;
		};
		Boxes bandana = b().ink(paisley).hug(4.75, 0.2, 24.35, 27, 0xC8323E);
		for (int i = 0; i < 7; i++) {
			double half = 3.6 * (1 - i / 7.0) + 0.25;
			bandana.box(-half, 23.95 - i * 0.42, -5, half, 24.37 - i * 0.42, -4.68, 0xC8323E);
		}
		bandana.ink(null).puff(-0.7, 25.3, 4.65, 0.7, 26.4, 5.1, 0.12, 0xA82531).turn(0, 0, 24, 0, 25.6, 5).box(-0.1, 24.1, 4.76, 0.8, 25.6, 4.95, 0xC8323E).turn(0, 0, -26, 0, 25.6, 5).box(-0.8, 24.4, 4.76, 0.1, 25.6, 4.93, 0xB52B37);
		model("bandana", "Bandana", "face", 0, bandana.part(""));

		mat = "fur";
		Boxes mustache = b().rod(new double[][] {{0, 26.15}, {1.1, 25.95}, {2.2, 25.75}, {3.1, 25.9}, {3.75, 26.4}, {3.95, 27}}, 1.25, 0.35, -4.95, 0.75, 0x4A2F1D);
		model("mustache", "Mustache", "face", 0, mustache.part(LEFT_RIGHT));
	}

	// ---- wings ----

	static String flap(double rest, double angle, double speed) {
		return "\"move\":\"flap\",\"rest\":" + n(rest) + ",\"angle\":" + n(angle) + ",\"speed\":" + n(speed);
	}

	static void wings() throws Exception {
		model("angel-wings", "Angel wings", "wings", 2, Wings.feathered(0.5, new int[] {0xB4C3DE, 0xF1F5FC}, new int[] {0xCBD7EA, 0xFFFFFF}, new int[] {0xDDE5F3, 0xFFFFFF}, 0xFFFFFF, false, flap(26, 11, 0.8)));
		model("dragon-wings", "Dragon wings", "wings", 3, Wings.skinned(0.5, 0xCF3F34, 0x6B1626, 0x3D1722, false, Wings.FINGERS, flap(31, 13, 0.9)));
		mat = "gem";
		Boxes stars = b().glow();
		for (double[] p : new double[][] {{9, 25}, {13, 28}, {16, 22}, {8, 17}, {18, 29}, {12, 20}, {6, 22}, {15, 26}, {19, 25}, {5, 17}}) {
			double y = p[1] - 4.2;
			stars.box(p[0], y, 2.6, p[0] + 0.45, y + 0.45, 3.4, 0xF0D0FF).box(p[0] - 0.25, y + 0.15, 2.8, p[0] + 0.7, y + 0.3, 3.2, 0xC58BFF);
		}
		model("void-wings", "Void wings", "wings", 3, Wings.skinned(0.5, 0x5A2CB0, 0x150A2C, 0x8E45EA, true, Wings.FINGERS, flap(31, 12, 0.8), stars.part("$")));
		model("butterfly-wings", "Butterfly wings", "wings", 2, Wings.flutter(Wings.butterfly(0xA5F0FF, 0x1C5FE0, 0x15172B), 0.45, flap(36, 14, 1.6)));
		model("phoenix-wings", "Phoenix wings", "wings", 3, Wings.feathered(0.5, new int[] {0xA31A1A, 0xFF7A1F}, new int[] {0xD93A1A, 0xFFB52E}, new int[] {0xFF7A1F, 0xFFE87A}, 0xFFC63A, true, flap(28, 14, 1)));
		model("crystal-wings", "Crystal wings", "wings", 2, Wings.crystals(new double[][] {{8, 18, -48, 30, 9, 0x59CDF5}, {10, 21, -14, 33, 9, 0x3FA9F0}, {9, 25, 20, 29, 8, 0x4F8DF0}, {7, 28, 52, 24, 7, 0x6B7BEF},
			{11, 19.5, -31, 17, 5, 0xA5ECFF}, {11, 23, 3, 18, 5, 0x9AD4FF}, {9, 26.5, 36, 15, 4.5, 0xA9B4FF}}, flap(18, 5, 0.6)));
	}

	// ---- things for the back ----

	static void backs() throws Exception {
		mat = "leather";
		int blue = 0x3E6FB5;
		int navy = 0x2A4A7C;
		Boxes pack = b().puff(-3.5, 13.8, 2.3, 3.5, 21.8, 5.6, 0.3, blue).puff(-3.65, 18.9, 2.25, 3.65, 22.2, 5.95, 0.3, navy).puff(-2.6, 14.3, 5.3, 2.6, 17.8, 6.7, 0.25, 0x4C80CB).puff(-2.75, 16.6, 5.4, 2.75, 18, 6.95, 0.2, navy)
			.puff(3.2, 14.2, 2.7, 4.25, 17.6, 5, 0.2, 0x35609F).puff(-4.25, 14.2, 2.7, -3.2, 17.6, 5, 0.2, 0x35609F);
		pack.box(-2.1, 17.4, 5.85, -1.4, 21.6, 6.1, 0x6B4326).box(1.4, 17.4, 5.85, 2.1, 21.6, 6.1, 0x6B4326).as("metal").box(-2.25, 18.6, 6, -1.25, 19.5, 6.3, 0xF2C14E).box(1.25, 18.6, 6, 2.25, 19.5, 6.3, 0xF2C14E)
			.box(-0.45, 16.7, 6.9, 0.45, 17.4, 7.15, 0xF2C14E);
		// A rolled up blanket on top.
		pack.as("cloth").turn(0, 0, 90, 0, 0, 0);
		pack.ink((x, y, z, c) -> Shade.floorMod(x, 1.6) < 0.35 ? 0xF3E3C0 : c).round(22.3, 4.1, 0.95, 0.95, -4.1, 4.1, 2, 0xC4493C).ink(null).round(22.3, 4.1, 0.55, 0.55, -4.2, 4.2, 1, 0x8F2F2A)
			.as("leather").round(22.3, 4.1, 1.06, 1.06, 1.6, 2.1, 2, 0x6B4326).round(22.3, 4.1, 1.06, 1.06, -2.1, -1.6, 2, 0x6B4326);
		model("backpack", "Backpack", "back", 0, pack.part(""), b().as("leather").box(1.8, 16, -2.65, 3, 24, -2.1, 0x35588F).box(1.8, 23.8, -2.65, 3, 24.05, 2.4, 0x35588F).as("metal").box(1.65, 19.4, -2.8, 3.15, 20.2, -2.6, 0xF2C14E)
			.part("\"mirror\":true,\"fixed\":true"));

		mat = "metal";
		int steel = 0xC9D3DE;
		Boxes sword = b().turn(0, 0, 44, 0, 18, 3).rows(6.2, 21.8, 0.6, 2.75, 3.15, 0xE6EDF5, y -> y < 8.6 ? (y - 6) * 0.42 : 1.1).rows(7.6, 21.8, 0.6, 2.6, 3.3, steel, y -> y < 9 ? (y - 7.4) * 0.36 : 0.62)
			.box(-0.2, 9.4, 2.52, 0.2, 21.6, 3.38, 0x8696AA).as("smooth").glow();
		for (double y : new double[] {11.4, 13.6, 15.8, 18}) {
			sword.box(-0.14, y, 2.46, 0.14, y + 1.1, 3.44, 0x7FD8FF);
		}
		sword.dull().as("metal").box(-2.7, 21.9, 2.45, 2.7, 22.9, 3.45, 0xF2C14E).box(-3.3, 21.4, 2.55, -2.3, 22.6, 3.35, 0xFFD467).box(2.3, 21.4, 2.55, 3.3, 22.6, 3.35, 0xFFD467).box(-3.6, 21, 2.65, -2.9, 21.9, 3.25, 0xF2C14E).box(2.9, 21, 2.65, 3.6, 21.9, 3.25, 0xF2C14E)
			.as("gem").box(-0.55, 21.85, 2.3, 0.55, 22.95, 3.6, 0x3C8CF0).as("leather").ink((x, y, z, c) -> Shade.floorMod(x * 0.6 + y, 0.8) < 0.25 ? 0x2E1810 : c).box(-0.5, 22.9, 2.5, 0.5, 26.2, 3.4, 0x7A4429).ink(null)
			.as("metal").box(-0.8, 26.2, 2.35, 0.8, 27.3, 3.55, 0xF2C14E).box(-0.5, 27.3, 2.5, 0.5, 27.7, 3.4, 0xFFD467).as("gem").box(-0.4, 26.45, 2.22, 0.4, 27.05, 3.68, 0xE23A4E);
		model("hero-sword", "Hero sword", "back", 1, sword.part(""));

		mat = "smooth";
		Boxes katana = b().turn(0, 0, 43, 0, 18, 3).rows(7.6, 21.5, 0.7, 2.55, 3.35, 0x22252E, y -> y < 8.4 ? 0.5 : 0.62).as("metal").box(-0.7, 7.4, 2.5, 0.7, 8.4, 3.4, 0xC9973C).box(-0.68, 13, 2.5, 0.68, 13.35, 3.4, 0xC9973C)
			.box(-0.72, 20.9, 2.45, 0.72, 21.5, 3.45, 0xC9973C).as("cloth").box(-0.76, 17.4, 2.42, 0.76, 18.2, 3.48, 0xB4283C).box(-0.76, 18.9, 2.42, 0.76, 19.5, 3.48, 0xB4283C).box(0.6, 15.6, 2.7, 0.95, 17.6, 3.1, 0x8E1D2E)
			.as("metal").box(-1.3, 21.5, 2.3, 1.3, 21.85, 3.6, 0xE0AC45).box(-1, 21.5, 2.15, 1, 21.85, 3.75, 0xE0AC45)
			.as("cloth").ink((x, y, z, c) -> Math.abs(Shade.floorMod(y, 1.1) - 0.55) + Math.abs(x) * 0.9 < 0.34 ? 0xF1E7D6 : c).box(-0.5, 21.85, 2.5, 0.5, 26.6, 3.4, 0xA2243A).ink(null).as("metal").box(-0.58, 26.6, 2.45, 0.58, 27.2, 3.45, 0xC9973C);
		model("twin-katanas", "Twin katanas", "back", 2, katana.part(LEFT_RIGHT));

		mat = "metal";
		Shade.Paint tank = (x, y, z, c) -> y > 17 && y < 18.6 ? y > 17.25 && y < 18.35 ? 0xE5484D : 0xFFFFFF : y < 15.2 && y > 14.6 ? Shade.floorMod(x + y, 0.8) < 0.4 ? 0x24262D : 0xF5C22E : c;
		Boxes jet = b().ink(tank).round(2.35, 3.9, 1.65, 1.6, 13.8, 21, 3, 0xE4E8ED).ink(null).round(2.35, 3.9, 1.45, 1.4, 21, 21.8, 2, 0xE5484D).round(2.35, 3.9, 1.1, 1.05, 21.8, 22.5, 2, 0xE5484D).round(2.35, 3.9, 0.6, 0.6, 22.5, 23, 1, 0xF07B7E)
			.round(2.35, 3.9, 1.72, 1.67, 20.6, 21, 3, 0x9AA4B2).round(2.35, 3.9, 1.72, 1.67, 13.6, 14, 3, 0x9AA4B2).round(2.35, 3.9, 1, 1, 12.9, 13.6, 2, 0x3E434D).round(2.35, 3.9, 1.35, 1.3, 12.2, 12.9, 2, 0x565C68)
			.box(3.9, 14.6, 3.3, 4.4, 17.2, 4.5, 0xE5484D).box(3.95, 14.3, 3.5, 4.3, 14.6, 4.9, 0xC23238)
			.as("smooth").glow().round(2.35, 3.9, 0.95, 0.95, 11.2, 12.2, 2, 0xFF7A1F).round(2.35, 3.9, 0.72, 0.72, 10, 11.2, 2, 0xFFA32B).round(2.35, 3.9, 0.45, 0.45, 8.9, 10, 1, 0xFFE07A).box(2.15, 8.1, 3.7, 2.55, 8.9, 4.1, 0xFFF6CF);
		Boxes frame = b().as("metal").box(-0.8, 14.6, 2.3, 0.8, 21.4, 3.2, 0x5A616D).box(-0.95, 19.6, 2.35, 0.95, 20.3, 3.7, 0x3E434D).box(-0.95, 15.4, 2.35, 0.95, 16.1, 3.7, 0x3E434D)
			.box(-0.65, 17, 3.1, 0.65, 18.9, 3.5, 0x2B2F38).as("smooth").glow().box(-0.4, 18.2, 3.45, 0.4, 18.65, 3.6, 0x59E08A).box(-0.4, 17.75, 3.45, 0.1, 18.05, 3.6, 0xFFD447).box(-0.4, 17.3, 3.45, -0.15, 17.6, 3.6, 0xFF5C4D);
		model("jetpack", "Jetpack", "back", 3, jet.part(LEFT_RIGHT), frame.part(""));

		mat = "wood";
		Boxes.Shape body = y -> {
			double low = 3.15 * Math.sqrt(Math.max(0, 1 - Math.pow((y - 11.4) / 3.3, 2)));
			double top = 2.35 * Math.sqrt(Math.max(0, 1 - Math.pow((y - 16.2) / 2.7, 2)));
			return Math.max(Math.max(low, top), y > 11.4 && y < 16.2 ? 1.95 : 0);
		};
		Shade.Paint sound = (x, y, z, c) -> {
			// The guitar hangs at an angle, so its own up and side come first.
			double[] p = spin(x, y, 44, 0, 18);
			double d = Math.hypot(p[0], p[1] - 14.7);
			double edge = body.half(p[1]) - Math.abs(p[0]);
			return z < 3.85 ? 0x7A3517 : d < 0.95 ? 0x1C100B : d < 1.12 ? 0xE8DCC8 : d < 1.3 ? 0x3A1D10 : edge < 0.3 ? 0x5E2912 : edge < 0.8 ? 0xA84A1C : c;
		};
		Boxes guitar = b().turn(0, 0, -44, 0, 18, 3).ink(sound).rows(8.1, 18.9, 0.45, 2.35, 3.9, 0xDD7F35, body).ink(null).box(-0.6, 16.6, 3.9, 0.6, 18.9, 4.15, 0x2E1A10).box(-0.6, 18.9, 2.9, 0.6, 26, 3.75, 0x4A2B1A).box(-0.6, 18.9, 3.7, 0.6, 26, 4.15, 0x2E1A10)
			.box(-1.1, 10.4, 3.9, 1.1, 11, 4.2, 0x2A1810).as("smooth");
		for (int i = 0; i < 8; i++) {
			guitar.box(-0.6, 17.4 + i * 1.05, 4.1, 0.6, 17.52 + i * 1.05, 4.2, 0xC9CED6);
		}
		for (int i = 0; i < 4; i++) {
			guitar.box(-0.42 + i * 0.26, 10.7, 4.18, -0.36 + i * 0.26, 26.2, 4.25, 0xF4EFE2);
		}
		guitar.as("wood").box(-0.95, 26, 2.7, 0.95, 28.3, 3.6, 0x2E1A10).as("metal");
		for (int i = 0; i < 3; i++) {
			guitar.box(-1.4, 26.3 + i * 0.7, 3, -0.95, 26.65 + i * 0.7, 3.4, 0xE8D7A8).box(0.95, 26.3 + i * 0.7, 3, 1.4, 26.65 + i * 0.7, 3.4, 0xE8D7A8);
		}
		model("guitar", "Guitar", "back", 1, guitar.part(""));

		mat = "leather";
		double[][] plates = {{0, 21.2}, {0, 18}, {0, 14.8}, {2.5, 19.7}, {-2.5, 19.7}, {2.5, 16.4}, {-2.5, 16.4}, {2.4, 22.6}, {-2.4, 22.6}, {2.4, 13.4}, {-2.4, 13.4}, {4.6, 18}, {-4.6, 18}};
		Shade.Paint scutes = (x, y, z, c) -> {
			double first = 99;
			double second = 99;
			for (double[] p : plates) {
				double d = Math.hypot(x - p[0], y - p[1]);
				second = d < first ? first : Math.min(second, d);
				first = Math.min(first, d);
			}
			double line = second - first;
			return line < 0.3 ? 0x1F5A34 : line < 0.62 ? 0x35864A : first < 0.55 ? 0x8FDE97 : first < 1 ? 0x63C277 : c;
		};
		Boxes shellBack = b().turn(90, 0, 0, 0, 0, 0).round(0, -17.7, 4.4, 5.6, 2.3, 3, 4, 0xEBDCA8).round(0, -18, 4.25, 5.5, 3, 3.3, 4, 0xC9B57A).ink(scutes).round(0, -18, 4.15, 5.35, 3.3, 4.1, 4, 0x4AA862).round(0, -18, 3.8, 4.9, 4.1, 4.8, 4, 0x4AA862)
			.round(0, -18, 3.15, 4.1, 4.8, 5.4, 3, 0x4AA862).round(0, -18, 2.2, 2.9, 5.4, 5.85, 3, 0x4AA862).round(0, -18, 1.1, 1.5, 5.85, 6.1, 2, 0x4AA862);
		model("turtle-shell", "Turtle shell", "back", 1, shellBack.part(""));
	}

	// ---- things that come and go with the year ----

	private static Boxes egg(Boxes b, double cx, double cy, double cz, int color, int stripe, boolean wavy) {
		b.as("smooth").ink((x, y, z, c) -> {
			double up = y - cy + (wavy ? Math.sin(Math.atan2(z - cz, x - cx) * 5) * 0.16 : 0);
			return Math.abs(up) < 0.24 ? 0xFFFFFF : Math.abs(Math.abs(up) - 0.62) < 0.17 ? stripe : c;
		});
		double[] r = {0.75, 1.15, 1.32, 1.36, 1.28, 1.08, 0.78, 0.4};
		for (int i = 0; i < r.length; i++) {
			b.round(cx, cz, r[i], r[i], cy - 1.4 + i * 0.4, cy - 1 + i * 0.4, 2, color);
		}
		return b.ink(null);
	}

	static void seasons() throws Exception {
		season = "christmas";
		mat = "fur";
		Boxes santa = b().hug(5.15, 0.35, 30.3, 32.4, 0xFFFFFF).hug(4.95, 0.4, 30, 32.7, 0xF6F7FA).as("cloth");
		for (int i = 0; i < 9; i++) {
			double t = i / 8.0;
			double r = 4.5 * Math.pow(1 - t, 0.8) + 0.75;
			santa.round(2.9 * t * t, 0.6 * t, r, r, 32.6 + i * 0.65, 33.25 + i * 0.65, 3, mix(0xD8262F, 0xBE1A25, t));
		}
		santa.as("fur").ball(3.3, 38.9, 0.6, 1.6, 7, 0xFFFFFF);
		model("santa-hat", "Santa hat", "hat", 1, santa.part(""));

		mat = "wood";
		int bark = 0x8A5A33;
		Boxes antlers = b().rod(new double[][] {{2, 31.6}, {2.7, 33.6}, {4, 35.4}, {4.9, 37}, {4.7, 38.8}}, 1.15, 0.5, 0, 1.1, bark).rod(new double[][] {{2.8, 33.8}, {4.7, 34.2}, {6, 35.1}, {6.3, 36.4}}, 0.85, 0.4, 0, 0.85, bark)
			.rod(new double[][] {{4.1, 35.6}, {2.9, 36.8}, {2.7, 38}}, 0.7, 0.4, 0, 0.7, bark).rod(new double[][] {{4.9, 37}, {6, 37.9}, {6.2, 38.8}}, 0.6, 0.35, 0, 0.6, 0x9B6A40);
		antlers.as("fur").turn(0, 18, 14, 4.6, 31, 0).box(4.5, 30.6, -0.3, 6.9, 32, 0.4, 0x9C6B42).box(6.9, 30.85, -0.25, 7.5, 31.75, 0.35, 0x9C6B42).box(4.9, 30.9, -0.45, 6.8, 31.7, -0.25, 0xF0C7A8);
		model("antlers", "Reindeer antlers", "hat", 1, antlers.part(LEFT_RIGHT), b().as("smooth").glow().ball(0, 25.4, -5, 0.8, 5, 0xFF3B3B).box(-0.45, 25.65, -5.86, -0.1, 25.95, -5.7, 0xFFD6D0).part(""));

		mat = "smooth";
		double[][] stick = new double[12][];
		for (int i = 0; i < 6; i++) {
			stick[i] = spin(0, 7 + i * 3, 45, 0, 16.5);
		}
		double[][] hook = {{-0.4, 23.3}, {-1.3, 24.1}, {-2.5, 24.1}, {-3.4, 23.3}, {-3.7, 22.1}, {-3.7, 20.9}};
		for (int i = 0; i < 6; i++) {
			stick[6 + i] = spin(hook[i][0], hook[i][1], 45, 0, 16.5);
		}
		Shade.Paint candy = (x, y, z, c) -> {
			double[] p = spin(x, y, -45, 0, 16.5);
			// Stripes run along the stick and follow it around the hook.
			double way = p[1] < 22.6 && p[0] > -2 ? p[1] : 22.6 + Math.atan2(p[1] - 22.3, p[0] + 1.85) * 1.85;
			double at = Shade.floorMod(way + p[0] * 0.35, 2.3);
			return at < 0.95 ? 0xD8262F : at > 1.45 && at < 1.65 ? 0x3FAE5A : c;
		};
		Boxes cane = b().ink(candy).rod(stick, 1.7, 1.7, 3.15, 1.15, 0xFFFFFF).rod(stick, 1.15, 1.15, 3.15, 1.65, 0xFFFFFF).ink(null).as("cloth");
		double[] knot = spin(0, 18.6, 45, 0, 16.5);
		cane.turn(0, 0, 45, knot[0], knot[1], 0).box(knot[0] - 0.95, knot[1] - 0.45, 2.3, knot[0] + 0.95, knot[1] + 0.45, 4, 0x2F9E4A).box(knot[0] - 2.3, knot[1] - 0.7, 3.5, knot[0] - 0.4, knot[1] + 0.7, 4.05, 0x3FBE5E)
			.box(knot[0] + 0.4, knot[1] - 0.7, 3.5, knot[0] + 2.3, knot[1] + 0.7, 4.05, 0x3FBE5E).as("metal").box(knot[0] - 0.45, knot[1] - 0.45, 3.9, knot[0] + 0.45, knot[1] + 0.45, 4.2, 0xF5C22E);
		model("candy-cane", "Candy cane", "back", 1, cane.part(""));
		Capes.christmas();
		Pets.snowman();

		season = "new_year";
		Capes.newYear();
		topHat("gold-top-hat", "Midnight top hat", 2, 0x23264A, 0xF5BE41, true);

		season = "valentine";
		model("cupid-wings", "Cupid wings", "wings", 2, Wings.feathered(0.36, new int[] {0xE86C96, 0xFFC2D5}, new int[] {0xF58FB2, 0xFFE0EA}, new int[] {0xFFB9CF, 0xFFFFFF}, 0xFFF1F5, false, flap(24, 18, 1.8)));
		Boxes hearts = band(b(), 0xF2B3A0, 0xFFD9C7);
		for (int i = 0; i < 4; i++) {
			hearts.turn(0, i * 90, 0, 0, 30, 0).as("smooth").glow();
			for (double x : new double[] {-3, 0, 3}) {
				heart(hearts, x, x == 0 ? 32.5 : 32, x == 0 ? 0.55 : 0.4, -5.35, -4.75, x == 0 ? 0xFF3F70 : 0xFF7FA3);
			}
			hearts.dull();
		}
		Boxes big = heart(b().as("smooth").glow(), 0, 36.2, 0.72, -0.65, 0.65, 0xFF4F7B);
		heart(big, 0, 36.2, 0.5, -0.85, 0.85, 0xFF86A6);
		model("heart-crown", "Heart crown", "hat", 1, big.part("\"move\":\"spin\",\"speed\":0.8"), hearts.part(""));

		season = "easter";
		Capes.easter();
		mat = "straw";
		Boxes basket = b().round(0, 4.75, 3.7, 2.05, 12, 13, 4, 0xA8733C).round(0, 4.75, 3.95, 2.25, 13, 15, 4, 0xB57F45).round(0, 4.75, 4.15, 2.4, 15, 17, 4, 0xBD884C).round(0, 4.75, 4.35, 2.5, 17, 17.9, 4, 0xD9A562).round(0, 4.75, 4.05, 2.3, 14.2, 14.7, 4, 0xF3E3C0);
		egg(basket, -2.4, 18.9, 4.6, 0xFF8FB3, 0xFFF3B0, true);
		egg(basket, 0.1, 19.3, 4.2, 0x86DDB4, 0xC9B6FF, false);
		egg(basket, 2.45, 18.8, 4.7, 0xFFE36B, 0xF58A5B, true);
		egg(basket, -0.9, 18.5, 5.9, 0xA9C4FF, 0xFF8FB3, false);
		egg(basket, 1.3, 18.4, 5.9, 0xC9B6FF, 0x86DDB4, true);
		basket.as("cloth").box(-0.6, 16.6, 7.1, 0.6, 17.6, 7.6, 0xE0568A).box(-2.2, 16.3, 7.05, -0.5, 17.9, 7.45, 0xFF8FB3).box(0.5, 16.3, 7.05, 2.2, 17.9, 7.45, 0xFF8FB3);
		model("egg-basket", "Egg basket", "back", 1, basket.part(""));
		Pets.chick();

		season = "summer";
		mat = "smooth";
		Shade.Paint sea = (x, y, z, c) -> {
			double line = Shade.floorMod(x * 0.8 + y, 4.2);
			return line < 0.4 ? 0xF4FEFF : line > 0.6 && line < 0.8 ? 0xC8F5FF : ramp((28.4 - y) / 1.9, 0x9DEBFA, 0x52C4EA, 0x3AA3DC);
		};
		int rubber = 0x27365A;
		Boxes mask = b().box(-3.9, 28.4, -5.15, 3.9, 28.85, -4.55, rubber).box(-4.15, 26.7, -5.1, -3.6, 28.6, -4.55, rubber).box(3.6, 26.7, -5.1, 4.15, 28.6, -4.55, rubber).box(-3.7, 26.3, -5.1, -1, 26.8, -4.55, rubber).box(1, 26.3, -5.1, 3.7, 26.8, -4.55, rubber)
			.puff(-1.15, 26.2, -5.5, 1.15, 27.5, -4.6, 0.15, 0x31436F).ink(sea).box(-3.7, 26.7, -5, 3.7, 28.5, -4.6, 0x7FE0F5).ink(null).hug(4.7, 0.1, 27.3, 28, 0x1F2A44).as("metal").box(4.7, 27.2, -4, 4.95, 28.1, -3.3, 0xD9DEE6).box(-4.95, 27.2, -4, -4.7, 28.1, -3.3, 0xD9DEE6);
		Boxes tube = b().as("smooth").round(5.4, -2.6, 0.6, 0.6, 24.2, 32.2, 1, 0xFFB52E).round(5.4, -2.6, 0.75, 0.75, 32.2, 33.3, 1, 0xFF5C4D).round(5.4, -2.6, 0.7, 0.7, 28.4, 29, 1, 0x1F2A44).round(5.4, -2.6, 0.72, 0.72, 30.6, 31, 1, 0xFFF1C4)
			.round(5.4, -2.6, 0.66, 0.66, 33.3, 33.8, 1, 0xE0453A);
		model("snorkel", "Snorkel", "face", 0, mask.part(""), tube.part("\"lower\":5.2"));

		mat = "smooth";
		Boxes.Shape board = y -> {
			double t = (y - 3.2) / 26.6;
			return 2.75 * Math.pow(Math.sin(Math.PI * Math.pow(t, 0.82)), 0.55);
		};
		Shade.Paint waves = (x, y, z, c) -> {
			double[] p = spin(x, y, -48, 0, 16);
			double edge = board.half(p[1]) - Math.abs(p[0]);
			if (edge < 0.28) {
				return 0xFF7A59;
			}
			if (Math.abs(p[0]) < 0.12) {
				return 0xB98A5A;
			}
			double w = p[1] + Math.sin(p[0] * 1.5) * 0.55;
			// A flower near the nose.
			double fx = p[0] + 0.1;
			double fy = p[1] - 24;
			double petal = Math.hypot(fx, fy) / (0.75 + 0.45 * Math.cos(Math.atan2(fy, fx) * 5));
			return petal < 0.35 ? 0xFFD447 : petal < 1.15 ? 0xFF6F91 : w > 17.6 && w < 19 ? 0x22B8CF : w > 16 && w < 17.1 ? 0xFFC94D : w > 14.4 && w < 15.5 ? 0xFF7A59 : w < 8 ? ramp((8 - w) / 4, 0x9BE6EE, 0x22B8CF) : c;
		};
		Boxes surf = b().turn(0, 0, 48, 0, 16, 3).ink(waves).rows(3.2, 29.8, 0.55, 2.35, 3.05, 0xFFF4DC, board).rows(3.7, 29.3, 0.8, 2.3, 3.12, 0xFFF4DC, y -> Math.max(0, board.half(y) - 0.3)).ink(null)
			.box(-0.14, 4.6, 3, 0.14, 6.8, 4, 0x1C8FA3).box(-0.14, 4.3, 3.6, 0.14, 5.2, 4.3, 0x1C8FA3).box(-1.6, 6.4, 3, -1.35, 7.9, 3.7, 0x1C8FA3).box(1.35, 6.4, 3, 1.6, 7.9, 3.7, 0x1C8FA3);
		model("surfboard", "Surfboard", "back", 1, surf.part(""));
		Capes.summer();

		season = "halloween";
		mat = "smooth";
		Boxes pumpkin = b();
		int orange = 0xE8801F;
		for (int i = 0; i < 4; i++) {
			pumpkin.turn(0, i * 90, 0, 0, 30, 0).box(-1.55, 30.3, -5.3, 1.55, 35.3, -4, orange).box(1.75, 30.5, -5.15, 4.3, 35, -4, orange).box(-4.3, 30.5, -5.15, -1.75, 35, -4, orange).box(4.3, 30.6, -4.9, 4.85, 34.9, -4.2, 0xD8741A)
				.box(-1.4, 35.3, -4.3, 1.4, 35.8, -1, 0xF08C2A).box(1.6, 35, -4.2, 3.7, 35.5, -1.6, 0xEC8624).box(-3.7, 35, -4.2, -1.6, 35.5, -1.6, 0xEC8624);
		}
		pumpkin.plain().box(-4.85, 30.3, -4.85, 4.85, 34.9, 4.85, 0xB95C10).box(-3.9, 34.9, -3.9, 3.9, 35.2, 3.9, 0xC9680F);
		pumpkin.as("wood").box(-0.75, 35.2, -0.75, 0.75, 36.2, 0.75, 0x5F7F32).box(-0.6, 36.2, -0.55, 0.7, 37, 0.75, 0x6B8E3A).box(-0.35, 37, -0.3, 1.1, 37.6, 0.7, 0x7CA045)
			.as("cloth").turn(0, 0, -14, 0.8, 35.8, 0).box(0.7, 35.7, -1.3, 3, 35.95, 0.6, 0x4F9A3A).box(3, 35.7, -0.9, 3.8, 35.95, 0.2, 0x4F9A3A).plain().as("smooth");
		int cut = 0x5A2806;
		for (int s = -1; s < 2; s += 2) {
			for (int i = 0; i < 4; i++) {
				double half = 1.05 - i * 0.27;
				pumpkin.dull().box(s * 2.4 - half - 0.15, 32.7 + i * 0.45, -5.38, s * 2.4 + half + 0.15, 33.25 + i * 0.45, -5, cut).glow().box(s * 2.4 - half + 0.1, 32.85 + i * 0.45, -5.42, s * 2.4 + half - 0.1, 33.15 + i * 0.45, -5.2, 0xFFE36B);
			}
		}
		pumpkin.dull().box(-3.3, 31, -5.38, 3.3, 32.2, -5, cut).box(-3.8, 31.6, -5.36, 3.8, 32.6, -5, cut).glow().box(-3, 31.2, -5.42, 3, 31.95, -5.2, 0xFFC83A).box(-3.55, 31.75, -5.42, 3.55, 32.35, -5.2, 0xFFE36B)
			.dull().box(-1.9, 31.9, -5.46, -1.1, 32.4, -5.2, orange).box(1.1, 31.9, -5.46, 1.9, 32.4, -5.2, orange).box(-0.4, 31.15, -5.46, 0.4, 31.6, -5.2, orange);
		model("pumpkin-hat", "Pumpkin hat", "hat", 1, pumpkin.part(""));
		model("bat-wings", "Bat wings", "wings", 1, Wings.skinned(0.42, 0x66509A, 0x2A1F42, 0x241C3A, false, Wings.BAT, flap(31, 16, 2)));
		Pets.ghost();
		season = "";
	}

	// ---- auras: a small picture for the shop, the particles are Minecraft's ----

	static void aura(String id, String name, int tier, String particle, String pattern, String colors, String... rows) throws Exception {
		BufferedImage i = new BufferedImage(rows[0].length(), rows.length, BufferedImage.TYPE_INT_ARGB);
		String[] c = colors.split(" ");
		for (int y = 0; y < rows.length; y++) {
			for (int x = 0; x < rows[y].length(); x++) {
				char k = rows[y].charAt(x);
				if (k != '.') {
					i.setRGB(x, y, 0xFF000000 | Integer.parseInt(c[k - 'a'], 16));
				}
			}
		}
		add(id, name, "aura", tier, "\"particle\":\"" + particle + "\",\"pattern\":\"" + pattern + "\",\"image\":\"" + png(finer(finer(i))) + "\"");
	}

	/** Twice as many pixels, with the steps along slanted edges smoothed out. */
	private static BufferedImage finer(BufferedImage i) {
		int w = i.getWidth();
		int h = i.getHeight();
		BufferedImage out = new BufferedImage(w * 2, h * 2, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int p = i.getRGB(x, y);
				int up = y > 0 ? i.getRGB(x, y - 1) : 0;
				int down = y < h - 1 ? i.getRGB(x, y + 1) : 0;
				int left = x > 0 ? i.getRGB(x - 1, y) : 0;
				int right = x < w - 1 ? i.getRGB(x + 1, y) : 0;
				boolean mixed = up != down && left != right;
				out.setRGB(x * 2, y * 2, mixed && left == up ? left : p);
				out.setRGB(x * 2 + 1, y * 2, mixed && up == right ? right : p);
				out.setRGB(x * 2, y * 2 + 1, mixed && left == down ? left : p);
				out.setRGB(x * 2 + 1, y * 2 + 1, mixed && down == right ? right : p);
			}
		}
		return out;
	}

	static void auras() throws Exception {
		String[] flame = {"...a....", "...aa...", "..aab.a.", ".aabbaa.", ".abbbba.", "aabccbaa", "abbccbba", ".abccba."};
		String[] note = {"....aa..", "....aaa.", "....a.aa", "....a..a", "....a...", ".aaaa...", "aaaaa...", ".aaa...."};
		aura("hearts-aura", "Hearts", 1, "heart", "above", "F0405E FFA3B5 B8213F", "........", ".aa..aa.", "abbaaaaa", "abaaaaaa", ".aaaaac.", "..aaac..", "...ac...", "........");
		aura("flame-aura", "Flame ring", 1, "flame", "ring", "E5531D FF9D2B FFE27A", flame);
		aura("soul-aura", "Soul spiral", 2, "soul", "helix", "1A7F92 35D0DC C5FBFF", flame);
		aura("snow-aura", "Snowfall", 1, "snow", "around", "D9F1FF", "...a....", ".a.a.a..", "..aaa...", "aaa.aaa.", "..aaa...", ".a.a.a..", "...a....", "........");
		aura("music-aura", "Music", 1, "note", "above", "5CC2FF", note);
		aura("starlight-aura", "Starlight", 2, "star", "helix", "FFF2C2 FFFFFF", "...a....", "...a....", "..aba...", "aabbbaa.", "..aba...", "...a....", "...a....", "........");
		aura("cherry-aura", "Cherry petals", 0, "cherry", "around", "F59ABF FFD3E3", "........", ".aa..a..", ".aba.ab.", "..aa.aa.", "........", ".a..aa..", ".ab.aba.", ".aa..aa.");
		aura("firefly-aura", "Fireflies", 0, "firefly", "around", "F6E25A 8A8F3A", "........", ".b......", "bab..b..", ".b..bab.", ".....b..", "..b.....", ".bab....", "..b.....");
		aura("static-aura", "Static", 1, "spark", "around", "FFE25C FFF7C9", "....aa..", "...ab...", "..ab....", ".abbba..", "...ba...", "..ba....", ".ba.....", ".a......");
		aura("rift-aura", "Rift steps", 2, "portal", "steps", "5B2BB3 A45CFF E3C4FF", "........", "..aaaa..", ".abbbba.", "abbccbba", "abbccbba", ".abbbba.", "..aaaa..", "........");
	}
}
