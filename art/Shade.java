import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

/**
 * Paints the faces of a model's boxes with four pixels for every unit. The light comes from the shape itself: corners
 * that stick out catch some, corners between two boxes and places under others get darker. That way many small boxes
 * look like one thing.
 */
final class Shade {
	static final int DENSE = 4;

	/** A color for a place on the model, for stripes, dots and other patterns. */
	interface Paint {
		int at(double x, double y, double z, int base);
	}

	static final class Cube {
		final double[] from;
		final double[] to;
		/** Turned around x, then y, then z by these degrees, around the origin. Null if it isn't. */
		double[] rotate;
		double[] origin;
		int color;
		String mat;
		boolean glow;
		Paint paint;
		boolean mirror;
		boolean moves;
		int part = -1;
		double[] m;
		double[] low;
		double[] high;

		Cube(double[] from, double[] to) {
			this.from = from;
			this.to = to;
		}

		void ready() {
			m = matrix(rotate);
			low = new double[] {1e9, 1e9, 1e9};
			high = new double[] {-1e9, -1e9, -1e9};
			for (int i = 0; i < 8; i++) {
				double[] p = place((i & 1) == 0 ? from[0] : to[0], (i & 2) == 0 ? from[1] : to[1], (i & 4) == 0 ? from[2] : to[2]);
				for (int k = 0; k < 3; k++) {
					low[k] = Math.min(low[k], p[k]);
					high[k] = Math.max(high[k], p[k]);
				}
			}
		}

		double[] place(double x, double y, double z) {
			if (m == null) {
				return new double[] {x, y, z};
			}
			double a = x - origin[0];
			double b = y - origin[1];
			double c = z - origin[2];
			return new double[] {m[0] * a + m[1] * b + m[2] * c + origin[0], m[3] * a + m[4] * b + m[5] * c + origin[1], m[6] * a + m[7] * b + m[8] * c + origin[2]};
		}

		double[] direct(double x, double y, double z) {
			return m == null ? new double[] {x, y, z} : new double[] {m[0] * x + m[1] * y + m[2] * z, m[3] * x + m[4] * y + m[5] * z, m[6] * x + m[7] * y + m[8] * z};
		}

		boolean has(double x, double y, double z) {
			if (m != null) {
				double a = x - origin[0];
				double b = y - origin[1];
				double c = z - origin[2];
				x = m[0] * a + m[3] * b + m[6] * c + origin[0];
				y = m[1] * a + m[4] * b + m[7] * c + origin[1];
				z = m[2] * a + m[5] * b + m[8] * c + origin[2];
			}
			return x > from[0] && x < to[0] && y > from[1] && y < to[1] && z > from[2] && z < to[2];
		}

		boolean near(double[] a, double[] b, double by, boolean flip) {
			double x0 = flip ? -high[0] : low[0];
			double x1 = flip ? -low[0] : high[0];
			return x0 < b[0] + by && x1 > a[0] - by && low[1] < b[1] + by && high[1] > a[1] - by && low[2] < b[2] + by && high[2] > a[2] - by;
		}
	}

	private Shade() {
	}

	static double[] matrix(double[] r) {
		if (r == null || r[0] == 0 && r[1] == 0 && r[2] == 0) {
			return null;
		}
		double cx = Math.cos(Math.toRadians(r[0]));
		double sx = Math.sin(Math.toRadians(r[0]));
		double cy = Math.cos(Math.toRadians(r[1]));
		double sy = Math.sin(Math.toRadians(r[1]));
		double cz = Math.cos(Math.toRadians(r[2]));
		double sz = Math.sin(Math.toRadians(r[2]));
		return new double[] {cz * cy, cz * sy * sx - sz * cx, cz * sy * cx + sz * sx, sz * cy, sz * sy * sx + cz * cx, sz * sy * cx - cz * sx, -sy, cy * sx, cy * cx};
	}

	private record Other(Cube cube, boolean flip) {
		boolean has(double x, double y, double z) {
			return cube.has(flip ? -x : x, y, z);
		}
	}

	private static boolean solid(List<Other> near, double x, double y, double z) {
		for (Other o : near) {
			if (o.has(x, y, z)) {
				return true;
			}
		}
		return false;
	}

	/** Directions over half a ball: around, and up from the surface. */
	private static final double[][] RAYS = new double[18][];

	static {
		for (int i = 0; i < RAYS.length; i++) {
			double up = 0.25 + 0.7 * i / (RAYS.length - 1);
			double a = i * 2.39996;
			double side = Math.sqrt(1 - up * up);
			RAYS[i] = new double[] {Math.cos(a) * side, Math.sin(a) * side, up};
		}
	}

	/** Paints one face, or returns null when nobody can ever see it. Faces run north, east, south, west, up, down. */
	static BufferedImage face(List<Cube> all, Cube c, int f, List<Cube> under) {
		double w = f == 1 || f == 3 ? c.to[2] - c.from[2] : c.to[0] - c.from[0];
		double h = f > 3 ? c.to[2] - c.from[2] : c.to[1] - c.from[1];
		if (w <= 0 || h <= 0) {
			return null;
		}
		int pw = Math.max(1, (int) Math.round(w * DENSE));
		int ph = Math.max(1, (int) Math.round(h * DENSE));
		double[][] normals = {{0, 0, -1}, {1, 0, 0}, {0, 0, 1}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}};
		double[][] rights = {{-1, 0, 0}, {0, 0, -1}, {1, 0, 0}, {0, 0, 1}, {1, 0, 0}, {1, 0, 0}};
		double[][] downs = {{0, -1, 0}, {0, -1, 0}, {0, -1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
		double[][] starts = {{c.to[0], c.to[1], c.from[2]}, {c.to[0], c.to[1], c.to[2]}, {c.from[0], c.to[1], c.to[2]}, {c.from[0], c.to[1], c.from[2]},
			{c.from[0], c.to[1], c.from[2]}, {c.from[0], c.from[1], c.to[2]}};
		double[] n = c.direct(normals[f][0], normals[f][1], normals[f][2]);
		double[] r = c.direct(rights[f][0], rights[f][1], rights[f][2]);
		double[] d = c.direct(downs[f][0], downs[f][1], downs[f][2]);
		double[] s = starts[f];
		List<Other> near = new ArrayList<>();
		for (Cube o : all) {
			if (o == c || o.part == c.part || !o.moves && !c.moves) {
				if (o != c && o.near(c.low, c.high, 2.2, false)) {
					near.add(new Other(o, false));
				}
				if (o.mirror && o.near(c.low, c.high, 2.2, true)) {
					near.add(new Other(o, true));
				}
			}
		}
		List<Other> seen = new ArrayList<>(near);
		for (Cube o : under) {
			seen.add(new Other(o, false));
		}
		seen.add(new Other(c, false));
		int[] out = new int[pw * ph];
		boolean[] hidden = new boolean[pw * ph];
		IntStream.range(0, ph).parallel().forEach(py -> {
			for (int px = 0; px < pw; px++) {
				double u = (px + 0.5) / pw * w;
				double v = (py + 0.5) / ph * h;
				double[] p = c.place(s[0] + rights[f][0] * u + downs[f][0] * v, s[1] + rights[f][1] * u + downs[f][1] * v, s[2] + rights[f][2] * u + downs[f][2] * v);
				if (solid(near, p[0] + n[0] * 0.02, p[1] + n[1] * 0.02, p[2] + n[2] * 0.02)) {
					hidden[py * pw + px] = true;
					out[py * pw + px] = 0xFF000000 | c.color;
					continue;
				}
				double dark = 0;
				for (double[] ray : RAYS) {
					double dx = r[0] * ray[0] + d[0] * ray[1] + n[0] * ray[2];
					double dy = r[1] * ray[0] + d[1] * ray[1] + n[1] * ray[2];
					double dz = r[2] * ray[0] + d[2] * ray[1] + n[2] * ray[2];
					if (solid(seen, p[0] + dx * 0.4, p[1] + dy * 0.4, p[2] + dz * 0.4)) {
						dark += 1;
					} else if (solid(seen, p[0] + dx, p[1] + dy, p[2] + dz)) {
						dark += 0.6;
					} else if (solid(seen, p[0] + dx * 2, p[1] + dy * 2, p[2] + dz * 2)) {
						dark += 0.3;
					}
				}
				dark /= RAYS.length;
				// Which of the edges around stick out: right, left, down, up.
				double edge = 0;
				double[][] ways = {r, {-r[0], -r[1], -r[2]}, d, {-d[0], -d[1], -d[2]}};
				double small = Math.min(w, h);
				if (small > 0.7) {
					for (int k = 0; k < 4; k++) {
						double[] t = ways[k];
						double x = p[0] - n[0] * 0.12;
						double y = p[1] - n[1] * 0.12;
						double z = p[2] - n[2] * 0.12;
						double by = 0.26;
						if (!solid(seen, x + t[0] * by, y + t[1] * by, z + t[2] * by)) {
							// Light from above, a little from the front.
							edge += t[1] > 0.4 ? 0.9 : t[1] < -0.4 ? -0.55 : 0.35;
						}
					}
				}
				double level = Math.clamp(edge, -0.7, 1.2) - 3.4 * Math.pow(dark, 1.15);
				level += f > 3 ? n[1] * 0.35 : 0;
				if (c.glow) {
					level = level * 0.35 + 0.25;
				}
				level += grain(c.mat, p, n, u, v, w, h, small);
				int base = c.paint == null ? c.color : c.paint.at(p[0], p[1], p[2], c.color);
				out[py * pw + px] = 0xFF000000 | Cosmetics.tone(base, Math.rint(level * 5) / 5);
			}
		});
		boolean any = false;
		for (boolean b : hidden) {
			any |= !b;
		}
		if (!any) {
			return null;
		}
		BufferedImage image = new BufferedImage(pw, ph, BufferedImage.TYPE_INT_ARGB);
		image.setRGB(0, 0, pw, ph, out, 0, pw);
		return image;
	}

	/** What a material adds: threads, hair, grain, shine. */
	private static double grain(String mat, double[] p, double[] n, double u, double v, double w, double h, double small) {
		double x = p[0];
		double y = p[1];
		double z = p[2];
		// How far around, for things that run around the head or the body.
		double around = Math.abs(n[1]) > 0.7 ? x : Math.abs(n[0]) > 0.7 ? z : x;
		double soft = cloud(x * 0.45, y * 0.45, z * 0.45) - 0.5;
		return switch (mat) {
			case "fur" -> {
				double lean = around + Math.sin(y * 1.1) * 0.3;
				double down = Math.abs(n[1]) > 0.7 ? z : y;
				double s = noise(lean * 3.6, down * 1.15, (Math.abs(n[1]) > 0.7 ? y : x + z) * 0.4);
				yield (s - 0.5) * 2.3 + soft * 0.7;
			}
			case "knit" -> {
				double a = floorMod(around, 1);
				double way = Math.abs(n[1]) > 0.7 ? z : y;
				double row = floorMod(way * 1.33 + Math.abs(a - 0.5) * 1.3, 1);
				yield (a < 0.13 || a > 0.87 ? -0.9 : 0.25) + (row < 0.3 ? -0.65 : 0.2);
			}
			case "straw" -> {
				double ring = Math.abs(n[1]) > 0.7 ? Math.hypot(x, z) : y;
				double turn = Math.abs(n[1]) > 0.7 ? Math.atan2(z, x) * 5 : around;
				int band = (int) Math.floor(ring * 1.6);
				boolean over = Math.floorMod((int) Math.floor(turn * 1.1 + (band & 1) * 0.5), 2) == 0;
				double in = floorMod(ring * 1.6, 1);
				yield (over ? 0.35 : -0.25) + (in < 0.2 ? -0.8 : in > 0.7 ? 0.25 : 0) + (noise(turn * 4, band * 3.1, 2) - 0.5) * 0.8;
			}
			case "wood" -> {
				boolean lying = w > h;
				double along = lying ? u : v;
				double across = lying ? v : u;
				double line = noise(across * 3.4 + noise(along * 0.5, across, 4) * 0.9, along * 0.22, x + z);
				yield (line < 0.33 ? -0.8 : line > 0.7 ? 0.45 : 0) + soft * 0.6;
			}
			case "metal" -> {
				double shine = Math.sin(y * 0.9 + around * 0.55 + n[0] * 1.2);
				yield (shine > 0.86 ? 1.3 : shine > 0.7 ? 0.7 : shine < -0.6 ? -0.45 : 0) + (noise(around * 0.6, y * 5, z) - 0.5) * 0.35;
			}
			case "gem" -> {
				double s = u / w + v / h;
				yield s < 0.55 ? 1.7 : s < 0.8 ? 0.7 : s > 1.45 ? -1.2 : s > 1.2 ? -0.5 : 0;
			}
			case "leather" -> {
				double pores = noise(x * 2.9, y * 2.9, z * 2.9);
				double edge = Math.min(Math.min(u, w - u), Math.min(v, h - v));
				boolean seam = small > 2.4 && edge > 0.26 && edge < 0.5 && Math.floorMod((int) Math.floor((u + v) * 2), 3) != 0;
				yield seam ? 1.2 : (pores < 0.3 ? -0.45 : pores > 0.76 ? 0.3 : 0) + soft * 0.9;
			}
			case "smooth" -> {
				double shine = Math.sin(y * 0.6 - x * 0.5 + z * 0.4);
				yield shine > 0.93 ? 0.4 : soft * 0.35;
			}
			case "scale" -> {
				double way = Math.abs(n[1]) > 0.7 ? z : y;
				int row = (int) Math.floor(way * 1.6);
				double a = floorMod(around * 1.4 + (row & 1) * 0.5, 1) - 0.5;
				double b = floorMod(way * 1.6, 1);
				yield b < Math.abs(a) * 0.9 ? -0.75 : b > 0.75 ? 0.4 : 0.05;
			}
			default -> {
				// Woven cloth.
				int a = (int) Math.floor(around * DENSE);
				int b = (int) Math.floor((Math.abs(n[1]) > 0.7 ? z : y) * DENSE);
				yield ((a + b & 1) == 0 ? 0.13 : -0.13) + soft * 1.1;
			}
		};
	}

	static double floorMod(double a, double b) {
		return a - Math.floor(a / b) * b;
	}

	/** Smooth noise between 0 and 1. */
	static double noise(double x, double y, double z) {
		int x0 = (int) Math.floor(x);
		int y0 = (int) Math.floor(y);
		int z0 = (int) Math.floor(z);
		double a = ease(x - x0);
		double b = ease(y - y0);
		double c = ease(z - z0);
		double sum = 0;
		for (int i = 0; i < 8; i++) {
			int dx = i & 1;
			int dy = i >> 1 & 1;
			int dz = i >> 2;
			int h = (x0 + dx) * 374761393 + (y0 + dy) * 668265263 + (z0 + dz) * 1440662683;
			h = (h ^ h >>> 13) * 1274126177;
			sum += ((h ^ h >>> 16) & 1023) / 1023.0 * (dx == 0 ? 1 - a : a) * (dy == 0 ? 1 - b : b) * (dz == 0 ? 1 - c : c);
		}
		return sum;
	}

	private static double ease(double t) {
		return t * t * (3 - 2 * t);
	}

	static double cloud(double x, double y, double z) {
		return noise(x, y, z) * 0.6 + noise(x * 2.1 + 7, y * 2.1, z * 2.1) * 0.4;
	}
}
