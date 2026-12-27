package dev.flowza.launcher.core;

import com.google.gson.Gson;
import dev.flowza.shared.Layers;
import dev.flowza.shared.Season;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.imageio.ImageIO;

/** One thing a player can wear. Reads the same files as the class of this name in the mod, so change both together. */
public final class Cosmetic {
	private static final Gson GSON = new Gson();
	private static final int ATLAS = 128;

	public enum Type {
		CAPE("Capes"), HAT("Hats"), FACE("Face"), WINGS("Wings"), BACK("Back"), AURA("Auras"), PET("Pets");

		public final String title;

		Type(String title) {
			this.title = title;
		}
	}

	public enum Rarity {
		COMMON("#A7ADB5"), RARE("#5B97FF"), EPIC("#BB7BFF"), LEGENDARY("#FFB52E");

		public final String color;

		Rarity(String color) {
			this.color = color;
		}

		public String title() {
			return name().charAt(0) + name().substring(1).toLowerCase(Locale.ROOT);
		}
	}

	public static final class Data {
		public String name;
		public String type;
		public String rarity = "common";
		public int price;
		public String image;
		public int frames = 1;
		public int frameTicks = 3;
		public String season;
		public boolean fly;
		public List<Part> parts = List.of();
	}

	public static final class Part {
		public String move = "still";
		public float[] pivot = {0, 0, 0};
		public float speed = 1;
		public float angle;
		public float rest;
		public boolean mirror;
		/** Straps and the like, which stay on the body when the rest makes room for a cape. */
		public boolean fixed;
		/** How far it moves down to stay clear of a hat. */
		public float lower;
		public List<Box> boxes = List.of();
	}

	public static final class Box {
		public float[] from;
		public float[] to;
		public float[] rotate;
		public float[] origin;
		public String color;
		public boolean glow;
		public Map<String, float[]> uv;
	}

	private record Piece(Part part, boolean flipped, List<Figure.Quad> quads) {
		float[] at(double ticks) {
			return moved(part, flipped, ticks);
		}
	}

	/** Where a part has moved to at this moment. */
	static float[] moved(Part part, boolean flipped, double ticks) {
		int side = flipped ? -1 : 1;
		float[] pivot = {part.pivot[0] * side, part.pivot[1], part.pivot[2]};
		return switch (part.move) {
			case "flap" -> Figure.around(pivot, Figure.rotate(0, (float) (-side * (part.rest + Math.sin(ticks * 0.13 * part.speed) * part.angle)), 0));
			case "spin" -> Figure.around(pivot, Figure.rotate(0, (float) Math.toDegrees(ticks * 0.1 * part.speed * side), 0));
			case "wag" -> Figure.around(pivot, Figure.rotate(0, (float) Math.sin(ticks * 0.35 * part.speed) * part.angle, 0));
			case "bob" -> Figure.move(0, (float) Math.sin(ticks * 0.08 * part.speed) * part.angle, 0);
			default -> Figure.identity();
		};
	}

	public final String id;
	public final Data data;
	public final Type type;
	public final Rarity rarity;
	public final Season season;
	private Figure.Picture picture;
	private List<Piece> pieces;
	private float[] reach;

	Cosmetic(String id, String json) {
		Data d = GSON.fromJson(json, Data.class);
		if (!id.matches("[a-z0-9_-]{1,40}") || d == null || d.name == null || d.name.isBlank() || d.frames < 1 || d.price < 0) {
			throw new IllegalArgumentException("Not a cosmetic: " + id);
		}
		this.id = id;
		data = d;
		type = Type.valueOf(d.type.toUpperCase(Locale.ROOT));
		rarity = Rarity.valueOf(d.rarity.toUpperCase(Locale.ROOT));
		season = Season.of(d.season);
	}

	private synchronized void bake() {
		if (pieces != null) {
			return;
		}
		pieces = List.of();
		try {
			if (data.image != null) {
				BufferedImage read = ImageIO.read(new ByteArrayInputStream(Base64.getDecoder().decode(data.image)));
				if (read == null || read.getWidth() > 2048 || read.getHeight() > 4096) {
					throw new IOException("no usable picture");
				}
				picture = Figure.Picture.of(read);
			}
			if (type != Type.CAPE && type != Type.AURA) {
				bakeModel();
			}
		} catch (IOException | RuntimeException e) {
			System.err.println("Could not prepare the cosmetic " + id + ": " + e);
		}
	}

	private void bakeModel() {
		int[] cursor = new int[3];
		if (picture == null) {
			for (Part part : data.parts) {
				for (Box box : part.boxes) {
					for (int f = 0; f < 6; f++) {
						place(size(box, f), cursor);
					}
				}
			}
			int height = Math.max(1, cursor[1] + cursor[2]);
			picture = new Figure.Picture(new int[ATLAS * height], ATLAS, height);
			cursor = new int[3];
		}
		List<Piece> made = new ArrayList<>();
		for (Part part : data.parts) {
			List<Figure.Quad> quads = new ArrayList<>();
			for (Box box : part.boxes) {
				box(box, cursor, quads);
			}
			made.add(new Piece(part, false, quads));
			if (part.mirror) {
				made.add(new Piece(part, true, quads.stream().map(Cosmetic::flip).toList()));
			}
		}
		pieces = made;
	}

	private static final String[] FACES = {"north", "east", "south", "west", "up", "down"};

	private static int[] size(Box b, int face) {
		int w = Math.max(1, Math.round(b.to[0] - b.from[0]));
		int h = Math.max(1, Math.round(b.to[1] - b.from[1]));
		int d = Math.max(1, Math.round(b.to[2] - b.from[2]));
		return switch (face) {
			case 0, 2 -> new int[] {w, h};
			case 1, 3 -> new int[] {d, h};
			default -> new int[] {w, d};
		};
	}

	private static int[] place(int[] size, int[] cursor) {
		if (cursor[0] + size[0] > ATLAS) {
			cursor[0] = 0;
			cursor[1] += cursor[2];
			cursor[2] = 0;
		}
		int[] at = {cursor[0], cursor[1]};
		cursor[0] += size[0];
		cursor[2] = Math.max(cursor[2], size[1]);
		return at;
	}

	private void box(Box b, int[] cursor, List<Figure.Quad> out) {
		float x0 = b.from[0];
		float y0 = b.from[1];
		float z0 = b.from[2];
		float x1 = b.to[0];
		float y1 = b.to[1];
		float z1 = b.to[2];
		float[][][] corners = {
			{{x1, y1, z0}, {x1, y0, z0}, {x0, y0, z0}, {x0, y1, z0}},
			{{x1, y1, z1}, {x1, y0, z1}, {x1, y0, z0}, {x1, y1, z0}},
			{{x0, y1, z1}, {x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}},
			{{x0, y1, z0}, {x0, y0, z0}, {x0, y0, z1}, {x0, y1, z1}},
			{{x0, y1, z0}, {x0, y1, z1}, {x1, y1, z1}, {x1, y1, z0}},
			{{x0, y0, z1}, {x0, y0, z0}, {x1, y0, z0}, {x1, y0, z1}},
		};
		float[][] normals = {{0, 0, -1}, {1, 0, 0}, {0, 0, 1}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}};
		float[] turn = Figure.identity();
		if (b.rotate != null) {
			float[] o = b.origin == null ? new float[] {(x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2} : b.origin;
			turn = Figure.around(o, Figure.rotate(b.rotate[0], b.rotate[1], b.rotate[2]));
		}
		for (int f = 0; f < 6; f++) {
			float[] uv;
			if (b.uv != null) {
				uv = b.uv.get(FACES[f]);
				if (uv == null) {
					continue;
				}
			} else {
				int[] size = size(b, f);
				int[] at = place(size, cursor);
				paint(at, size, 0xFF000000 | Integer.parseInt(b.color.substring(1), 16), b.glow);
				uv = new float[] {at[0] / (float) picture.width(), at[1] / (float) picture.height(),
					(at[0] + size[0]) / (float) picture.width(), (at[1] + size[1]) / (float) picture.height()};
			}
			float[][] placed = new float[4][];
			for (int i = 0; i < 4; i++) {
				placed[i] = Figure.apply(turn, corners[f][i][0], corners[f][i][1], corners[f][i][2], 1);
			}
			out.add(Figure.quad(placed, uv, Figure.apply(turn, normals[f][0], normals[f][1], normals[f][2], 0), b.glow));
		}
	}

	private void paint(int[] at, int[] size, int color, boolean glow) {
		for (int y = 0; y < size[1]; y++) {
			for (int x = 0; x < size[0]; x++) {
				int hash = (at[0] + x) * 374761393 + (at[1] + y) * 668265263;
				hash = (hash ^ hash >>> 13) * 1274126177;
				float by = glow ? 1 : 0.94f + ((hash ^ hash >>> 16) & 15) / 15f * 0.1f;
				picture.pixels()[(at[1] + y) * picture.width() + at[0] + x] = Figure.shade(color, by);
			}
		}
	}

	private static Figure.Quad flip(Figure.Quad q) {
		float[] v = new float[20];
		for (int i = 0; i < 4; i++) {
			System.arraycopy(q.corners(), (3 - i) * 5, v, i * 5, 5);
			v[i * 5] = -v[i * 5];
		}
		return new Figure.Quad(v, new float[] {-q.normal()[0], q.normal()[1], q.normal()[2]}, q.glow());
	}

	Figure.Picture picture() {
		bake();
		return picture;
	}

	/** How far this reaches: the smallest x of its right side, the largest x, the smallest z and the largest z. */
	float[] reach() {
		bake();
		if (reach == null) {
			reach = new float[] {Float.MAX_VALUE, 0, Float.MAX_VALUE, 0};
			for (Piece p : pieces) {
				if (p.part.fixed || p.flipped) {
					continue;
				}
				for (var q : p.quads) {
					for (int i = 0; i < 20; i += 5) {
						reach[0] = Math.min(reach[0], q.corners()[i]);
						reach[1] = Math.max(reach[1], Math.abs(q.corners()[i]));
						reach[2] = Math.min(reach[2], q.corners()[i + 2]);
						reach[3] = Math.max(reach[3], q.corners()[i + 2]);
					}
				}
			}
		}
		return reach;
	}

	/** How the things worn together share the space around the player. */
	static Layers layers(List<Cosmetic> worn, boolean cape, boolean hat) {
		float[] back = {0, 0, 0, 0};
		for (Cosmetic c : worn) {
			cape |= c.type == Type.CAPE;
			hat |= c.type == Type.HAT;
			back = c.type == Type.BACK ? c.reach() : back;
		}
		return new Layers(cape, hat, back[1], back[3]);
	}

	List<Figure.Shape> shapes(double ticks) {
		return shapes(ticks, Layers.ALONE);
	}

	List<Figure.Shape> shapes(double ticks, Layers layers) {
		bake();
		return pieces.stream().map(p -> new Figure.Shape(p.quads, picture, Figure.multiply(place(p.part, p.flipped, layers), p.at(ticks)))).toList();
	}

	/** Where a part goes to make room for the other things that are worn. */
	float[] place(Part part, boolean flipped, Layers layers) {
		if (type != Type.WINGS && type != Type.BACK || part.fixed) {
			return Figure.move(0, layers.hat() ? -part.lower : 0, 0);
		}
		float aside = type == Type.WINGS ? layers.aside(reach()[0]) : 0;
		float behind = type == Type.WINGS ? layers.behind(reach()[2]) : 0;
		return Figure.multiply(Figure.around(new float[] {0, Layers.COLLAR_Y, Layers.COLLAR_Z}, Figure.rotate(-layers.lean(), 0, 0)),
			Figure.move(flipped ? -aside : aside, 0, layers.out() + behind));
	}

	/** A square picture for the shop. */
	public int[] icon(int size) {
		bake();
		if (picture == null) {
			return new int[size * size];
		}
		int[] out = new int[size * size];
		if (type == Type.CAPE) {
			int unit = picture.width() / 64;
			int h = size * 9 / 10;
			int w = h * 10 / 16;
			stretch(unit, unit, unit * 10, unit * 16, out, size, (size - w) / 2, (size - h) / 2, w, h);
			return out;
		}
		if (type == Type.AURA) {
			int pad = size / 10;
			stretch(0, 0, picture.width(), picture.height(), out, size, pad, pad, size - 2 * pad, size - 2 * pad);
			return out;
		}
		boolean behind = type == Type.WINGS || type == Type.BACK;
		double yaw = behind ? 24 : 208;
		double pitch = behind ? 12 : 20;
		float[] view = Figure.multiply(Figure.rotate((float) pitch, 0, 0), Figure.rotate(0, (float) yaw, 0));
		float minX = Float.MAX_VALUE;
		float minY = Float.MAX_VALUE;
		float maxX = -Float.MAX_VALUE;
		float maxY = -Float.MAX_VALUE;
		List<Figure.Shape> shapes = shapes(0);
		for (Figure.Shape s : shapes) {
			float[] m = Figure.multiply(view, s.at());
			for (Figure.Quad q : s.quads()) {
				for (int i = 0; i < 20; i += 5) {
					float[] p = Figure.apply(m, q.corners()[i], q.corners()[i + 1], q.corners()[i + 2], 1);
					minX = Math.min(minX, p[0]);
					maxX = Math.max(maxX, p[0]);
					minY = Math.min(minY, -p[1]);
					maxY = Math.max(maxY, -p[1]);
				}
			}
		}
		float scale = size * 0.94f / Math.max(1, Math.max(maxX - minX, maxY - minY));
		return Figure.render(shapes, yaw, pitch, size, size, scale, size / 2f - (minX + maxX) / 2 * scale, size / 2f - (minY + maxY) / 2 * scale);
	}

	private void stretch(int sx, int sy, int sw, int sh, int[] to, int stride, int x, int y, int w, int h) {
		for (int j = 0; j < h; j++) {
			for (int i = 0; i < w; i++) {
				to[(y + j) * stride + x + i] = picture.pixels()[(sy + j * sh / h) * picture.width() + sx + i * sw / w];
			}
		}
	}
}
