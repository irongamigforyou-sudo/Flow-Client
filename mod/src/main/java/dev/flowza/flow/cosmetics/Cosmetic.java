package dev.flowza.flow.cosmetics;

import com.google.gson.Gson;
import com.mojang.blaze3d.platform.NativeImage;
import dev.flowza.flow.FlowClient;
import dev.flowza.shared.Layers;
import dev.flowza.shared.Season;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * One thing a player can wear, read from a JSON file. Models use Blockbench's coordinates: the player stands
 * on y 0 facing -z, the body spans y 12 to 24 and the head y 24 to 32.
 */
public final class Cosmetic {
	private static final Gson GSON = new Gson();
	private static final int ICON = 96;
	private static final int ATLAS = 128;

	public enum Type {
		CAPE("Capes"), HAT("Hats"), FACE("Face"), WINGS("Wings"), BACK("Back"), AURA("Auras"), PET("Pets");

		public final String title;

		Type(String title) {
			this.title = title;
		}

		boolean onHead() {
			return this == HAT || this == FACE;
		}
	}

	public enum Rarity {
		COMMON(0xFFA7ADB5), RARE(0xFF5B97FF), EPIC(0xFFBB7BFF), LEGENDARY(0xFFFFB52E);

		public final int color;

		Rarity(int color) {
			this.color = color;
		}
	}

	/** The file itself. */
	public static final class Data {
		public String name;
		public String type;
		public String rarity = "common";
		public int price;
		/** PNG in base64: a cape texture with its frames stacked, a model's texture, or an aura's picture. */
		public String image;
		public int frames = 1;
		public int frameTicks = 3;
		public List<Part> parts = List.of();
		public String particle;
		public String pattern;
		/** The time of the year it is sold in, or nothing for all year. */
		public String season;
		/** Whether a pet hovers instead of walking. */
		public boolean fly;
	}

	public static final class Part {
		/** still, flap, spin, bob, wag, or step for a pet's legs */
		public String move = "still";
		public float[] pivot = {0, 0, 0};
		public float speed = 1;
		public float angle;
		public float rest;
		/** Also draw the same part on the player's other side. */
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
		/** Per face (north, east, south, west, up, down): u1, v1, u2, v2 as shares of the image. */
		public Map<String, float[]> uv;
	}

	/** Four corners of x, y, z, u, v. */
	record Quad(float[] corners, Vector3f normal, boolean glow) {
	}

	record Piece(Part part, boolean flipped, List<Quad> quads) {
		/** Where the piece is at this moment, in Blockbench space. */
		Matrix4f at(float ticks) {
			return at(ticks, 0);
		}

		/** Walk is how far a pet has walked, and only moves its legs. */
		Matrix4f at(float ticks, float walk) {
			Matrix4f m = new Matrix4f();
			int side = flipped ? -1 : 1;
			float px = part.pivot[0] * side;
			switch (part.move) {
				case "flap" -> m.translate(px, part.pivot[1], part.pivot[2])
					.rotateY((float) Math.toRadians(-side * (part.rest + Math.sin(ticks * 0.13 * part.speed) * part.angle)))
					.translate(-px, -part.pivot[1], -part.pivot[2]);
				case "spin" -> m.translate(px, part.pivot[1], part.pivot[2]).rotateY(ticks * 0.1f * part.speed * side)
					.translate(-px, -part.pivot[1], -part.pivot[2]);
				case "wag" -> m.translate(px, part.pivot[1], part.pivot[2]).rotateY((float) Math.toRadians(Math.sin(ticks * 0.35 * part.speed) * part.angle))
					.translate(-px, -part.pivot[1], -part.pivot[2]);
				case "step" -> m.translate(px, part.pivot[1], part.pivot[2]).rotateX((float) (Math.sin(walk * part.speed) * Math.toRadians(part.angle) * side))
					.translate(-px, -part.pivot[1], -part.pivot[2]);
				case "bob" -> m.translate(0, (float) Math.sin(ticks * 0.08 * part.speed) * part.angle, 0);
				default -> { }
			}
			return m;
		}
	}

	public final String id;
	public final Data data;
	public final Type type;
	public final Rarity rarity;
	public final Season season;
	private NativeImage picture;
	private List<Piece> pieces;
	private float[] reach;
	private Identifier[] textures;
	private Identifier icon;

	public Cosmetic(String id, String json) {
		this(id, GSON.fromJson(json, Data.class));
	}

	public Cosmetic(String id, Data data) {
		if (!id.matches("[a-z0-9_-]{1,40}") || data == null || data.name == null || data.name.isBlank() || data.name.length() > 40) {
			throw new IllegalArgumentException("Not a cosmetic: " + id);
		}
		this.id = id;
		this.data = data;
		this.type = Type.valueOf(data.type.toUpperCase(java.util.Locale.ROOT));
		this.rarity = Rarity.valueOf(data.rarity.toUpperCase(java.util.Locale.ROOT));
		this.season = Season.of(data.season);
		if (type == Type.CAPE && data.image == null || data.frames < 1 || data.frames > 32 || data.price < 0) {
			throw new IllegalArgumentException("Not a cosmetic: " + id);
		}
	}

	public String json() {
		return GSON.toJson(data);
	}

	// ---- turning the file into something to draw, the first time it is needed ----

	private void bake() {
		if (textures != null) {
			return;
		}
		textures = new Identifier[0];
		pieces = List.of();
		try {
			if (data.image != null) {
				picture = NativeImage.read(Base64.getDecoder().decode(data.image));
				if (picture.getWidth() > 2048 || picture.getHeight() > 4096) {
					throw new IOException("picture too big");
				}
			}
			if (type == Type.CAPE) {
				bakeCape();
			} else if (type != Type.AURA) {
				bakeModel();
			}
		} catch (IOException | RuntimeException e) {
			FlowClient.LOG.warn("Could not prepare the cosmetic {}", id, e);
		}
	}

	private void bakeCape() {
		int w = picture.getWidth();
		int h = picture.getHeight() / data.frames;
		Identifier[] made = new Identifier[data.frames];
		for (int f = 0; f < data.frames; f++) {
			NativeImage frame = new NativeImage(w, h, false);
			for (int y = 0; y < h; y++) {
				for (int x = 0; x < w; x++) {
					frame.setPixel(x, y, picture.getPixel(x, f * h + y));
				}
			}
			made[f] = upload("cosmetic/" + id + "/" + f, frame);
		}
		textures = made;
	}

	private void bakeModel() {
		NativeImage atlas = picture;
		int[] cursor = new int[3];
		if (atlas == null) {
			picture = atlas = new NativeImage(ATLAS, atlasHeight(), true);
		}
		List<Piece> made = new ArrayList<>();
		for (Part part : data.parts) {
			List<Quad> quads = new ArrayList<>();
			for (Box box : part.boxes) {
				box(box, atlas, cursor, quads);
			}
			made.add(new Piece(part, false, quads));
			if (part.mirror) {
				made.add(new Piece(part, true, quads.stream().map(Cosmetic::flip).toList()));
			}
		}
		pieces = made;
		textures = new Identifier[] {upload("cosmetic/" + id, atlas)};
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

	/** Runs the packing without drawing, to learn how tall the texture has to be. */
	private int atlasHeight() {
		int[] cursor = new int[3];
		for (Part part : data.parts) {
			for (Box box : part.boxes) {
				for (int f = 0; f < 6; f++) {
					place(size(box, f), cursor);
				}
			}
		}
		return Math.max(1, cursor[1] + cursor[2]);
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

	private void box(Box b, NativeImage atlas, int[] cursor, List<Quad> out) {
		float x0 = b.from[0];
		float y0 = b.from[1];
		float z0 = b.from[2];
		float x1 = b.to[0];
		float y1 = b.to[1];
		float z1 = b.to[2];
		// Corners run top left, bottom left, bottom right, top right as seen from outside the box.
		float[][][] corners = {
			{{x1, y1, z0}, {x1, y0, z0}, {x0, y0, z0}, {x0, y1, z0}},
			{{x1, y1, z1}, {x1, y0, z1}, {x1, y0, z0}, {x1, y1, z0}},
			{{x0, y1, z1}, {x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}},
			{{x0, y1, z0}, {x0, y0, z0}, {x0, y0, z1}, {x0, y1, z1}},
			{{x0, y1, z0}, {x0, y1, z1}, {x1, y1, z1}, {x1, y1, z0}},
			{{x0, y0, z1}, {x0, y0, z0}, {x1, y0, z0}, {x1, y0, z1}},
		};
		float[][] normals = {{0, 0, -1}, {1, 0, 0}, {0, 0, 1}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}};
		Matrix4f turn = new Matrix4f();
		if (b.rotate != null) {
			float[] o = b.origin == null ? new float[] {(x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2} : b.origin;
			turn.translate(o[0], o[1], o[2])
				.rotate(new Quaternionf().rotationZYX((float) Math.toRadians(b.rotate[2]), (float) Math.toRadians(b.rotate[1]), (float) Math.toRadians(b.rotate[0])))
				.translate(-o[0], -o[1], -o[2]);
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
				paint(atlas, at, size, 0xFF000000 | Integer.parseInt(b.color.substring(1), 16), b.glow);
				uv = new float[] {at[0] / (float) atlas.getWidth(), at[1] / (float) atlas.getHeight(),
					(at[0] + size[0]) / (float) atlas.getWidth(), (at[1] + size[1]) / (float) atlas.getHeight()};
			}
			float[] v = new float[20];
			for (int i = 0; i < 4; i++) {
				Vector3f p = turn.transformPosition(new Vector3f(corners[f][i]));
				v[i * 5] = p.x;
				v[i * 5 + 1] = p.y;
				v[i * 5 + 2] = p.z;
				v[i * 5 + 3] = i < 2 ? uv[0] : uv[2];
				v[i * 5 + 4] = i == 0 || i == 3 ? uv[1] : uv[3];
			}
			out.add(new Quad(v, turn.transformDirection(new Vector3f(normals[f])), b.glow));
		}
	}

	/** Plain colors get the slight grain Minecraft's own textures have. */
	private static void paint(NativeImage atlas, int[] at, int[] size, int color, boolean glow) {
		for (int y = 0; y < size[1]; y++) {
			for (int x = 0; x < size[0]; x++) {
				int hash = (at[0] + x) * 374761393 + (at[1] + y) * 668265263;
				hash = (hash ^ hash >>> 13) * 1274126177;
				float by = glow ? 1 : 0.94f + ((hash ^ hash >>> 16) & 15) / 15f * 0.1f;
				atlas.setPixel(at[0] + x, at[1] + y, dev.flowza.flow.ui.Draw.shade(color, by));
			}
		}
	}

	private static Quad flip(Quad q) {
		float[] v = new float[20];
		for (int i = 0; i < 4; i++) {
			System.arraycopy(q.corners, (3 - i) * 5, v, i * 5, 5);
			v[i * 5] = -v[i * 5];
		}
		return new Quad(v, new Vector3f(-q.normal.x, q.normal.y, q.normal.z), q.glow);
	}

	private static Identifier upload(String path, NativeImage image) {
		Identifier at = FlowClient.id(path);
		DynamicTexture texture = new DynamicTexture(() -> "Flow " + path, image);
		Minecraft.getInstance().getTextureManager().register(at, texture);
		return at;
	}

	// ---- what the renderer and the shop use ----

	List<Piece> pieces() {
		bake();
		return pieces;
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

	/** Where a piece goes to make room for the other things that are worn. */
	Matrix4f place(Piece piece, Layers layers) {
		Matrix4f m = new Matrix4f();
		if (type != Type.WINGS && type != Type.BACK || piece.part.fixed) {
			return m.translate(0, layers.hat() ? -piece.part.lower : 0, 0);
		}
		float aside = type == Type.WINGS ? layers.aside(reach()[0]) : 0;
		float behind = type == Type.WINGS ? layers.behind(reach()[2]) : 0;
		return m.translate(0, Layers.COLLAR_Y, Layers.COLLAR_Z).rotateX((float) Math.toRadians(-layers.lean()))
			.translate(piece.flipped ? -aside : aside, -Layers.COLLAR_Y, -Layers.COLLAR_Z + layers.out() + behind);
	}

	/** The texture to use right now, or null if the file turned out to be broken. */
	Identifier texture(float ticks) {
		bake();
		return textures.length == 0 ? null : textures[Math.floorMod((int) (ticks / Math.max(1, data.frameTicks)), textures.length)];
	}

	/** A square picture for the shop. */
	public Identifier icon() {
		if (icon == null) {
			bake();
			NativeImage out = new NativeImage(ICON, ICON, true);
			try {
				if (picture != null && type == Type.CAPE) {
					int unit = picture.getWidth() / 64;
					stretch(picture, unit, unit, unit * 10, unit * 16, out, 21, 4, 54, 87);
				} else if (picture != null && type == Type.AURA) {
					stretch(picture, 0, 0, picture.getWidth(), picture.getHeight(), out, 8, 8, 80, 80);
				} else if (picture != null) {
					drawModel(out);
				}
			} catch (RuntimeException e) {
				FlowClient.LOG.warn("Could not draw a picture of {}", id, e);
			}
			icon = upload("cosmetic_icon/" + id, out);
		}
		return icon;
	}

	private static void stretch(NativeImage from, int sx, int sy, int sw, int sh, NativeImage to, int x, int y, int w, int h) {
		for (int j = 0; j < h; j++) {
			for (int i = 0; i < w; i++) {
				to.setPixel(x + i, y + j, from.getPixel(sx + i * sw / w, sy + j * sh / h));
			}
		}
	}

	private record Corner(float x, float y, float z, float u, float v) {
	}

	private void drawModel(NativeImage out) {
		boolean behind = type == Type.WINGS || type == Type.BACK;
		Matrix4f view = new Matrix4f().rotateX((float) Math.toRadians(behind ? 12 : 20)).rotateY((float) Math.toRadians(behind ? 24 : 180 + 28));
		List<Corner[]> faces = new ArrayList<>();
		List<Float> shades = new ArrayList<>();
		float minX = Float.MAX_VALUE;
		float minY = Float.MAX_VALUE;
		float maxX = -Float.MAX_VALUE;
		float maxY = -Float.MAX_VALUE;
		for (Piece piece : pieces) {
			Matrix4f m = new Matrix4f(view).mul(piece.at(0));
			for (Quad q : piece.quads) {
				Vector3f n = m.transformDirection(new Vector3f(q.normal));
				if (n.z <= 0) {
					continue;
				}
				Corner[] c = new Corner[4];
				for (int i = 0; i < 4; i++) {
					Vector3f p = m.transformPosition(new Vector3f(q.corners[i * 5], q.corners[i * 5 + 1], q.corners[i * 5 + 2]));
					c[i] = new Corner(p.x, -p.y, p.z, q.corners[i * 5 + 3], q.corners[i * 5 + 4]);
					minX = Math.min(minX, c[i].x);
					maxX = Math.max(maxX, c[i].x);
					minY = Math.min(minY, c[i].y);
					maxY = Math.max(maxY, c[i].y);
				}
				faces.add(c);
				shades.add(q.glow ? 1f : Math.clamp(0.66f + 0.26f * n.y + 0.22f * n.z - 0.08f * n.x, 0.45f, 1.08f));
			}
		}
		float scale = Math.min((ICON - 8) / Math.max(1, maxX - minX), (ICON - 8) / Math.max(1, maxY - minY));
		float ox = ICON / 2f - (minX + maxX) / 2 * scale;
		float oy = ICON / 2f - (minY + maxY) / 2 * scale;
		float[] depth = new float[ICON * ICON];
		java.util.Arrays.fill(depth, -Float.MAX_VALUE);
		for (int i = 0; i < faces.size(); i++) {
			Corner[] c = faces.get(i);
			triangle(out, depth, c[0], c[1], c[2], scale, ox, oy, shades.get(i));
			triangle(out, depth, c[0], c[2], c[3], scale, ox, oy, shades.get(i));
		}
		// A thin outline, so dark things stand out on the dark cards.
		int[] before = out.getPixels();
		for (int y = 1; y < ICON - 1; y++) {
			for (int x = 1; x < ICON - 1; x++) {
				int at = y * ICON + x;
				if (before[at] >>> 24 == 0 && (before[at - 1] | before[at + 1] | before[at - ICON] | before[at + ICON]) >>> 24 != 0) {
					out.setPixel(x, y, 0xFF6B737F);
				}
			}
		}
	}

	private void triangle(NativeImage out, float[] depth, Corner a, Corner b, Corner c, float scale, float ox, float oy, float shade) {
		float ax = a.x * scale + ox;
		float ay = a.y * scale + oy;
		float bx = b.x * scale + ox;
		float by = b.y * scale + oy;
		float cx = c.x * scale + ox;
		float cy = c.y * scale + oy;
		float area = (bx - ax) * (cy - ay) - (cx - ax) * (by - ay);
		if (Math.abs(area) < 1e-4) {
			return;
		}
		int x0 = Math.max(0, (int) Math.min(ax, Math.min(bx, cx)));
		int x1 = Math.min(ICON - 1, (int) Math.max(ax, Math.max(bx, cx)));
		int y0 = Math.max(0, (int) Math.min(ay, Math.min(by, cy)));
		int y1 = Math.min(ICON - 1, (int) Math.max(ay, Math.max(by, cy)));
		for (int y = y0; y <= y1; y++) {
			for (int x = x0; x <= x1; x++) {
				float wb = ((x + 0.5f - ax) * (cy - ay) - (cx - ax) * (y + 0.5f - ay)) / area;
				float wc = ((bx - ax) * (y + 0.5f - ay) - (x + 0.5f - ax) * (by - ay)) / area;
				float wa = 1 - wb - wc;
				if (wa < -1e-4 || wb < -1e-4 || wc < -1e-4) {
					continue;
				}
				float z = wa * a.z + wb * b.z + wc * c.z;
				if (z <= depth[y * ICON + x]) {
					continue;
				}
				int tx = Math.clamp((int) ((wa * a.u + wb * b.u + wc * c.u) * picture.getWidth()), 0, picture.getWidth() - 1);
				int ty = Math.clamp((int) ((wa * a.v + wb * b.v + wc * c.v) * picture.getHeight()), 0, picture.getHeight() - 1);
				int color = picture.getPixel(tx, ty);
				if (color >>> 24 > 100) {
					depth[y * ICON + x] = z;
					out.setPixel(x, y, dev.flowza.flow.ui.Draw.shade(color, shade));
				}
			}
		}
	}

	/** Gives the graphics card its memory back. */
	void discard() {
		var manager = Minecraft.getInstance().getTextureManager();
		if (textures != null) {
			for (Identifier t : textures) {
				manager.release(t);
			}
		}
		if (icon != null) {
			manager.release(icon);
		}
		// A model's texture owns the picture it was made from; the others only copied it.
		if (picture != null && (type == Type.CAPE || type == Type.AURA)) {
			picture.close();
		}
		textures = null;
		icon = null;
		picture = null;
		reach = null;
	}
}