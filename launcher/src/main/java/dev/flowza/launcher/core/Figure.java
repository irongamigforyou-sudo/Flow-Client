package dev.flowza.launcher.core;

import dev.flowza.shared.Layers;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Draws players and cosmetics without a graphics card. Uses Blockbench's coordinates: the player stands on
 * y 0 facing -z, the body spans y 12 to 24 and the head y 24 to 32.
 */
public final class Figure {
	/** Four corners of x, y, z, u, v, with u and v as shares of the picture. */
	record Quad(float[] corners, float[] normal, boolean glow) {
	}

	record Picture(int[] pixels, int width, int height) {
		static Picture of(BufferedImage image) {
			int w = image.getWidth();
			int h = image.getHeight();
			return new Picture(image.getRGB(0, 0, w, h, null, 0, w), w, h);
		}
	}

	/** Something to draw: quads, their picture and where they are. A solid shape has no insides to look into. */
	record Shape(List<Quad> quads, Picture picture, float[] at, boolean solid) {
		Shape(List<Quad> quads, Picture picture, float[] at) {
			this(quads, picture, at, true);
		}
	}

	private final Picture skin;
	private final List<Shape> body = new ArrayList<>();
	private final List<Quad> rightArm = new ArrayList<>();
	private final List<Quad> leftArm = new ArrayList<>();

	/** Takes a skin in today's 64 by 64 format. */
	public Figure(BufferedImage skin, boolean slim) {
		this.skin = Picture.of(skin);
		int arm = slim ? 3 : 4;
		List<Quad> still = new ArrayList<>();
		skinBox(still, 0, 0, -4, 24, -4, 8, 8, 8, 0);
		skinBox(still, 32, 0, -4, 24, -4, 8, 8, 8, 0.5f);
		skinBox(still, 16, 16, -4, 12, -2, 8, 12, 4, 0);
		skinBox(still, 16, 32, -4, 12, -2, 8, 12, 4, 0.25f);
		skinBox(still, 0, 16, 0, 0, -2, 4, 12, 4, 0);
		skinBox(still, 0, 32, 0, 0, -2, 4, 12, 4, 0.25f);
		skinBox(still, 16, 48, -4, 0, -2, 4, 12, 4, 0);
		skinBox(still, 0, 48, -4, 0, -2, 4, 12, 4, 0.24f);
		skinBox(rightArm, 40, 16, 4, 12, -2, arm, 12, 4, 0);
		skinBox(rightArm, 40, 32, 4, 12, -2, arm, 12, 4, 0.25f);
		skinBox(leftArm, 32, 48, -4 - arm, 12, -2, arm, 12, 4, 0);
		skinBox(leftArm, 48, 48, -4 - arm, 12, -2, arm, 12, 4, 0.25f);
		body.add(new Shape(still, this.skin, identity(), false));
	}

	private static void skinBox(List<Quad> out, int u, int v, float x, float y, float z, int w, int h, int d, float grow) {
		box(out, x - grow, y - grow, z - grow, x + w + grow, y + h + grow, z + d + grow, new float[][] {
			{u + d, v + d, w, h}, {u, v + d, d, h}, {u + d + w + d, v + d, w, h}, {u + d + w, v + d, d, h}, {u + d, v, w, d}, {u + d + w, v, w, d}}, 64, 64);
	}

	/** Areas run north, east, south, west, up, down, each as left, top, width, height on the picture. */
	private static void box(List<Quad> out, float x0, float y0, float z0, float x1, float y1, float z1, float[][] areas, float across, float down) {
		float[][][] corners = {
			{{x1, y1, z0}, {x1, y0, z0}, {x0, y0, z0}, {x0, y1, z0}},
			{{x1, y1, z1}, {x1, y0, z1}, {x1, y0, z0}, {x1, y1, z0}},
			{{x0, y1, z1}, {x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}},
			{{x0, y1, z0}, {x0, y0, z0}, {x0, y0, z1}, {x0, y1, z1}},
			{{x1, y1, z1}, {x1, y1, z0}, {x0, y1, z0}, {x0, y1, z1}},
			{{x1, y0, z1}, {x1, y0, z0}, {x0, y0, z0}, {x0, y0, z1}},
		};
		float[][] normals = {{0, 0, -1}, {1, 0, 0}, {0, 0, 1}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}};
		for (int f = 0; f < 6; f++) {
			float[] a = areas[f];
			out.add(quad(corners[f], new float[] {a[0] / across, a[1] / down, (a[0] + a[2]) / across, (a[1] + a[3]) / down}, normals[f], false));
		}
	}

	static Quad quad(float[][] corners, float[] uv, float[] normal, boolean glow) {
		float[] v = new float[20];
		for (int i = 0; i < 4; i++) {
			System.arraycopy(corners[i], 0, v, i * 5, 3);
			v[i * 5 + 3] = i < 2 ? uv[0] : uv[2];
			v[i * 5 + 4] = i == 0 || i == 3 ? uv[1] : uv[3];
		}
		return new Quad(v, normal, glow);
	}

	/** Everything to draw for a player wearing these at this moment. */
	private List<Shape> dressed(List<Cosmetic> worn, double ticks) {
		List<Shape> all = new ArrayList<>(body);
		float swing = (float) Math.sin(ticks * 0.067) * 3;
		all.add(new Shape(rightArm, skin, around(new float[] {5, 22, 0}, rotate(swing, 0, 3)), false));
		all.add(new Shape(leftArm, skin, around(new float[] {-5, 22, 0}, rotate(-swing, 0, -3)), false));
		Layers layers = Cosmetic.layers(worn, false, false);
		boolean pressed = worn.stream().anyMatch(c -> c.type == Cosmetic.Type.WINGS || c.type == Cosmetic.Type.BACK);
		for (Cosmetic c : worn) {
			if (c.type == Cosmetic.Type.CAPE) {
				Picture p = c.picture();
				if (p != null) {
					int frame = Math.floorMod((int) (ticks / Math.max(1, c.data.frameTicks)), c.data.frames);
					float down = 32f * c.data.frames;
					float top = 32f * frame;
					List<Quad> cape = new ArrayList<>();
					box(cape, -5, 8, 2.1f, 5, 24, 3.1f, new float[][] {{12, top + 1, 10, 16}, {11, top + 1, 1, 16}, {1, top + 1, 10, 16},
						{0, top + 1, 1, 16}, {1, top, 10, 1}, {11, top, 10, 1}}, 64, down);
					// Whatever lies on the cape keeps it from swinging.
					float lean = pressed ? Layers.LEAN : 9 + (float) Math.sin(ticks * 0.05) * 1.5f;
					all.add(new Shape(cape, p, around(new float[] {0, Layers.COLLAR_Y, Layers.COLLAR_Z}, rotate(-lean, 0, 0))));
				}
			} else if (c.type == Cosmetic.Type.PET) {
				// Beside its owner.
				float[] beside = move(-13, c.data.fly ? 12 : 0, -5);
				c.shapes(ticks).forEach(s -> all.add(new Shape(s.quads, s.picture, multiply(beside, s.at))));
			} else {
				all.addAll(c.shapes(ticks, layers));
			}
		}
		return all;
	}

	/** Yaw 0 faces the viewer. The player's height fills the given share of the picture. */
	public int[] draw(List<Cosmetic> worn, double yaw, double pitch, double ticks, int width, int height, float scale) {
		// Tilts around the middle of the body.
		return render(dressed(worn, ticks), yaw + 180, pitch, width, height, scale, width / 2f, height / 2f + 16 * scale * (float) Math.cos(Math.toRadians(pitch)));
	}

	static int[] render(List<Shape> shapes, double yaw, double pitch, int width, int height, float scale, float ox, float oy) {
		// Twice the size and then halved, which smooths the edges.
		int w = width * 2;
		int h = height * 2;
		int[] big = new int[w * h];
		float[] depth = new float[w * h];
		Arrays.fill(depth, -Float.MAX_VALUE);
		float[] view = multiply(rotate((float) pitch, 0, 0), rotate(0, (float) yaw, 0));
		for (Shape s : shapes) {
			float[] m = multiply(view, s.at);
			for (Quad q : s.quads) {
				float[] n = apply(m, q.normal[0], q.normal[1], q.normal[2], 0);
				if (s.solid && n[2] <= 0) {
					continue;
				}
				float[] c = new float[20];
				for (int i = 0; i < 4; i++) {
					float[] p = apply(m, q.corners[i * 5], q.corners[i * 5 + 1], q.corners[i * 5 + 2], 1);
					c[i * 5] = (p[0] * scale + ox) * 2;
					c[i * 5 + 1] = (-p[1] * scale + oy) * 2;
					c[i * 5 + 2] = p[2];
					c[i * 5 + 3] = q.corners[i * 5 + 3];
					c[i * 5 + 4] = q.corners[i * 5 + 4];
				}
				float shade = q.glow ? 1 : Math.clamp(0.7f + 0.24f * n[1] + 0.26f * n[2] - 0.1f * n[0], 0.45f, 1.06f);
				triangle(big, depth, w, h, c, 0, 5, 10, s.picture, shade);
				triangle(big, depth, w, h, c, 0, 10, 15, s.picture, shade);
			}
		}
		int[] out = new int[width * height];
		for (int y = 0; y < height; y++) {
			for (int x = 0; x < width; x++) {
				int a = 0;
				int r = 0;
				int g = 0;
				int b = 0;
				for (int k = 0; k < 4; k++) {
					int p = big[(y * 2 + (k >> 1)) * w + x * 2 + (k & 1)];
					if (p >>> 24 != 0) {
						a++;
						r += p >> 16 & 255;
						g += p >> 8 & 255;
						b += p & 255;
					}
				}
				if (a > 0) {
					out[y * width + x] = a * 255 / 4 << 24 | r / a << 16 | g / a << 8 | b / a;
				}
			}
		}
		return out;
	}

	private static void triangle(int[] out, float[] depth, int w, int h, float[] q, int a, int b, int c, Picture picture, float shade) {
		float ax = q[a];
		float ay = q[a + 1];
		float bx = q[b];
		float by = q[b + 1];
		float cx = q[c];
		float cy = q[c + 1];
		float area = (bx - ax) * (cy - ay) - (cx - ax) * (by - ay);
		if (Math.abs(area) < 1e-4) {
			return;
		}
		int x0 = Math.max(0, (int) Math.min(ax, Math.min(bx, cx)));
		int x1 = Math.min(w - 1, (int) Math.max(ax, Math.max(bx, cx)));
		int y0 = Math.max(0, (int) Math.min(ay, Math.min(by, cy)));
		int y1 = Math.min(h - 1, (int) Math.max(ay, Math.max(by, cy)));
		for (int y = y0; y <= y1; y++) {
			for (int x = x0; x <= x1; x++) {
				float wb = ((x + 0.5f - ax) * (cy - ay) - (cx - ax) * (y + 0.5f - ay)) / area;
				float wc = ((bx - ax) * (y + 0.5f - ay) - (x + 0.5f - ax) * (by - ay)) / area;
				float wa = 1 - wb - wc;
				if (wa < -1e-4 || wb < -1e-4 || wc < -1e-4) {
					continue;
				}
				float z = wa * q[a + 2] + wb * q[b + 2] + wc * q[c + 2];
				if (z <= depth[y * w + x]) {
					continue;
				}
				int tx = Math.clamp((int) ((wa * q[a + 3] + wb * q[b + 3] + wc * q[c + 3]) * picture.width), 0, picture.width - 1);
				int ty = Math.clamp((int) ((wa * q[a + 4] + wb * q[b + 4] + wc * q[c + 4]) * picture.height), 0, picture.height - 1);
				int color = picture.pixels[ty * picture.width + tx];
				if (color >>> 24 > 100) {
					depth[y * w + x] = z;
					out[y * w + x] = shade(color, shade);
				}
			}
		}
	}

	static int shade(int color, float by) {
		int r = Math.min(255, (int) ((color >> 16 & 255) * by));
		int g = Math.min(255, (int) ((color >> 8 & 255) * by));
		int b = Math.min(255, (int) ((color & 255) * by));
		return 0xFF000000 | r << 16 | g << 8 | b;
	}

	// ---- places in space, as three rows of four numbers ----

	static float[] identity() {
		return new float[] {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0};
	}

	static float[] move(float x, float y, float z) {
		return new float[] {1, 0, 0, x, 0, 1, 0, y, 0, 0, 1, z};
	}

	/** Turns by these degrees around x first, then y, then z. */
	static float[] rotate(float x, float y, float z) {
		double a = Math.toRadians(x);
		double b = Math.toRadians(y);
		double c = Math.toRadians(z);
		float[] rx = {1, 0, 0, 0, 0, (float) Math.cos(a), (float) -Math.sin(a), 0, 0, (float) Math.sin(a), (float) Math.cos(a), 0};
		float[] ry = {(float) Math.cos(b), 0, (float) Math.sin(b), 0, 0, 1, 0, 0, (float) -Math.sin(b), 0, (float) Math.cos(b), 0};
		float[] rz = {(float) Math.cos(c), (float) -Math.sin(c), 0, 0, (float) Math.sin(c), (float) Math.cos(c), 0, 0, 0, 0, 1, 0};
		return multiply(rz, multiply(ry, rx));
	}

	static float[] around(float[] pivot, float[] turn) {
		return multiply(move(pivot[0], pivot[1], pivot[2]), multiply(turn, move(-pivot[0], -pivot[1], -pivot[2])));
	}

	static float[] multiply(float[] a, float[] b) {
		float[] m = new float[12];
		for (int r = 0; r < 3; r++) {
			for (int c = 0; c < 4; c++) {
				m[r * 4 + c] = a[r * 4] * b[c] + a[r * 4 + 1] * b[4 + c] + a[r * 4 + 2] * b[8 + c] + (c == 3 ? a[r * 4 + 3] : 0);
			}
		}
		return m;
	}

	static float[] apply(float[] m, float x, float y, float z, float w) {
		return new float[] {m[0] * x + m[1] * y + m[2] * z + m[3] * w, m[4] * x + m[5] * y + m[6] * z + m[7] * w,
			m[8] * x + m[9] * y + m[10] * z + m[11] * w};
	}
}
