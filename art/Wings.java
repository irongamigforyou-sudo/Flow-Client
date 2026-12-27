import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

/** Wings are pictures in layers. They are thought of as 44 by 52 squares, with K by K pixels in every square. */
final class Wings {
	private static final int K = 3;
	private static final int W = 44;
	private static final int H = 52;

	static final int[][] FINGERS = {{43, 3}, {40, 22}, {29, 37}, {15, 42}};
	static final int[][] BAT = {{42, 6}, {36, 24}, {25, 33}, {13, 35}};

	private Wings() {
	}

	private static BufferedImage canvas() {
		return new BufferedImage(W * K, H * K, BufferedImage.TYPE_INT_ARGB);
	}

	private static int dim(int argb, double by) {
		int c = Cosmetics.mix(argb & 0xFFFFFF, 0x0A0A1C, by);
		return argb & 0xFF000000 | c;
	}

	/** One feather from its root: a bright quill, slanted barbs, a lit upper edge and a shadow on whatever lies under it. */
	private static void feather(BufferedImage i, double x, double y, double angle, double len, double wide, int root, int tip, int seed) {
		double cos = Math.cos(Math.toRadians(angle));
		double sin = Math.sin(Math.toRadians(angle));
		for (int py = 0; py < H * K; py++) {
			for (int px = 0; px < W * K; px++) {
				double dx = (px + 0.5) / K - x;
				double dy = (py + 0.5) / K - y;
				double u = dx * cos + dy * sin;
				double s = u / len;
				// Feathers bend a little toward their tips.
				double v = -dx * sin + dy * cos - s * s * wide * 0.7;
				if (s < 0 || s > 1.06) {
					continue;
				}
				double half = wide / 2 * (s < 0.2 ? 0.5 + s * 2.5 : 1) * (s > 0.68 ? Math.sqrt(Math.max(0, 1 - Math.pow((s - 0.68) / 0.32, 2))) : 1);
				// Small splits where the barbs came apart.
				double split = Shade.noise(seed * 3.7, s * 9, v > 0 ? 1 : 5);
				half -= split > 0.8 && s > 0.35 ? (split - 0.8) * 6 : 0;
				double over = Math.abs(v) - half;
				if (over > 0) {
					int under = i.getRGB(px, py);
					if (over < 1.1 && under >>> 24 != 0 && v > 0) {
						i.setRGB(px, py, dim(under, 0.34 * (1 - over / 1.1)));
					}
					continue;
				}
				double l = -0.8 + s * 1.3;
				double barb = Shade.floorMod(u - Math.abs(v) * 1.25, 1.35);
				l += barb < 0.4 ? -0.42 : barb > 1 ? 0.22 : 0;
				l += Math.abs(v) < 0.24 ? 1.1 : Math.abs(v) < 0.5 ? -0.45 : 0;
				l += v < 0 ? 0.35 : -0.3;
				l += over > -0.36 ? v > 0 ? -1.4 : 0.8 : 0;
				i.setRGB(px, py, 0xFF000000 | Cosmetics.tone(Cosmetics.mix(root, tip, Math.clamp(s * 1.1, 0, 1)), Math.rint(l * 5) / 5));
			}
		}
	}

	/** A bird's wing: long feathers at the back, three rows of shorter ones over them and the arm on top. */
	static String feathered(double size, int[] far, int[] middle, int[] near, int arm, boolean glow, String move) {
		BufferedImage[] layers = {canvas(), canvas(), canvas(), canvas()};
		for (int i = 0; i < 9; i++) {
			double s = i / 8.0;
			feather(layers[0], 17 - 5 * s, 6 + 4 * s, 66 - 100 * s, 22 + 5 * s, 5.6, far[0], far[1], i);
		}
		for (int i = 6; i >= 0; i--) {
			double s = i / 6.0;
			feather(layers[0], 13 - 11 * s, 9 + 9 * s, 70 + 20 * s, 25 - 6 * s, 5.4, far[0], far[1], 20 + i);
		}
		for (int i = 10; i >= 0; i--) {
			double s = i / 10.0;
			feather(layers[1], 17 - 15 * s, 6 + 12 * s, -28 + 118 * Math.min(1, s * 1.4), 17 - 3 * s, 5, middle[0], middle[1], 40 + i);
		}
		for (int i = 11; i >= 0; i--) {
			double s = i / 11.0;
			feather(layers[2], 17.5 - 16 * s, 5.5 + 12.5 * s, -20 + 112 * Math.min(1, s * 1.5), 10.5 - 1.5 * s, 4.2, near[0], near[1], 60 + i);
		}
		for (int i = 13; i >= 0; i--) {
			double s = i / 13.0;
			feather(layers[3], 17.5 - 16.5 * s, 5 + 13 * s, -10 + 100 * Math.min(1, s * 1.6), 5.8 - s, 3.2, Cosmetics.mix(near[0], near[1], 0.5), near[1], 80 + i);
		}
		double top = 18.4 + 20 * size;
		Cosmetics.mat = "fur";
		Boxes b = glow ? new Boxes().glow() : new Boxes();
		for (int i = 0; i < 4; i++) {
			b.sheet(0.5, top, 2.4 + i * 0.28, size / K, layers[i]);
		}
		double[][] line = {{0.7, 18.5}, {5.5, 14.6}, {11, 9.6}, {17, 5.5}};
		for (int i = 0; i < 3; i++) {
			b.bone(0.5 + line[i][0] * size, top - line[i][1] * size, 0.5 + line[i + 1][0] * size, top - line[i + 1][1] * size, (3.1 - i * 0.45) * size, 2.85, 1.15 - i * 0.12, arm);
		}
		return b.part("\"mirror\":true,\"pivot\":" + Cosmetics.v(0.5, 20, 2.6) + "," + move);
	}

	/** A bat's or dragon's wing: skin stretched between long fingers. */
	static String skinned(double size, int skin, int deep, int bone, boolean glowing, int[][] tips, String move, String... more) {
		BufferedImage i = canvas();
		double wx = 14;
		double wy = 5;
		List<Path2D> cells = new ArrayList<>();
		for (int k = 0; k + 1 < tips.length; k++) {
			int[] a = tips[k];
			int[] c = tips[k + 1];
			Path2D p = new Path2D.Double();
			p.moveTo(wx, wy);
			p.lineTo(a[0], a[1]);
			double mx = (a[0] + c[0]) / 2.0;
			double my = (a[1] + c[1]) / 2.0;
			p.quadTo(mx + (wx - mx) * 0.55, my + (wy - my) * 0.55, c[0], c[1]);
			p.closePath();
			cells.add(p);
		}
		int[] last = tips[tips.length - 1];
		Path2D body = new Path2D.Double();
		body.moveTo(wx, wy);
		body.lineTo(last[0], last[1]);
		body.quadTo(last[0] * 0.55, last[1] - 9, 0, 34);
		body.lineTo(0, 19);
		body.closePath();
		cells.add(body);
		int wide = W * K;
		int high = H * K;
		int[] cell = new int[wide * high];
		for (int y = 0; y < high; y++) {
			for (int x = 0; x < wide; x++) {
				for (int k = 0; k < cells.size(); k++) {
					cell[y * wide + x] = cells.get(k).contains((x + 0.5) / K, (y + 0.5) / K) ? k + 1 : cell[y * wide + x];
				}
			}
		}
		for (int py = 0; py < high; py++) {
			for (int px = 0; px < wide; px++) {
				int k = cell[py * wide + px];
				if (k == 0) {
					continue;
				}
				double x = (px + 0.5) / K;
				double y = (py + 0.5) / K;
				double angle = Math.atan2(y - wy, x - wx);
				double from = k <= tips.length - 1 ? Math.atan2(tips[k - 1][1] - wy, tips[k - 1][0] - wx) : Math.atan2(last[1] - wy, last[0] - wx);
				double to = k < tips.length ? Math.atan2(tips[k][1] - wy, tips[k][0] - wx) : Math.PI * 0.82;
				double s = Math.clamp((angle - from) / (to - from), 0, 1);
				double far = Math.hypot(x - wx, y - wy) / 32;
				// How close the lower edge is, for a dark seam with a thin light line over it.
				double edge = 3;
				for (int e = 1; e <= 3 * K; e++) {
					int ey = Math.min(high - 1, py + e);
					int ex = Math.min(wide - 1, px + e / 2);
					if (py + e >= high || cell[ey * wide + px] == 0 || cell[Math.min(high - 1, py + e / 2) * wide + ex] == 0) {
						edge = e / (double) K;
						break;
					}
				}
				double l = Math.sin(s * Math.PI) * 1.5 - 1;
				// Folds run from the wrist, veins branch off them.
				double fold = Math.sin(s * 19 + Shade.noise(far * 6, s * 3, k) * 2.2);
				l += fold > 0.75 ? 0.5 : fold < -0.8 ? -0.45 : 0;
				double vein = Shade.noise(s * 13 + far * 4, far * 10 - s * 4, k * 9);
				l += Math.abs(vein - 0.5) < 0.035 && far > 0.2 ? -0.75 : 0;
				l += edge < 0.5 ? -1.9 : edge < 0.9 ? 1 : edge < 1.6 ? -0.35 : 0;
				l += (Shade.cloud(x * 0.5, y * 0.5, 5) - 0.5) * 1.5;
				i.setRGB(px, py, 0xFF000000 | Cosmetics.tone(Cosmetics.mix(deep, skin, Math.clamp(far * 1.15, 0, 1)), Math.rint(l * 5) / 5));
			}
		}
		double top = 17.8 + 20 * size;
		Cosmetics.mat = "leather";
		Boxes b = new Boxes().sheet(0.5, top, 3, size / K, i);
		if (glowing) {
			b.glow();
		}
		double ax = 0.5 + wx * size;
		double ay = top - wy * size;
		for (int[] t : tips) {
			// Thick at the wrist, thin at the tip, with a knuckle between.
			double mx = wx + (t[0] - wx) * 0.5;
			double my = wy + (t[1] - wy) * 0.5;
			b.bone(ax, ay, 0.5 + mx * size, top - my * size, 1.5 * size, 3, 0.75, bone);
			b.bone(0.5 + mx * size, top - my * size, 0.5 + t[0] * size, top - t[1] * size, 0.95 * size, 3, 0.5, bone);
			b.bone(0.5 + mx * size - 0.1, top - my * size, 0.5 + mx * size + 0.1, top - my * size, 1.9 * size, 3, 0.9, Cosmetics.tone(bone, 1));
		}
		b.bone(0.6, top - 19 * size, 0.5 + wx * 0.5 * size, top - 11.4 * size, 3.1 * size, 3, 1.2, bone);
		b.bone(0.5 + wx * 0.5 * size, top - 11.4 * size, ax, ay, 2.5 * size, 3, 1.05, bone);
		b.bone(ax - 0.1, ay, ax + 0.1, ay, 3 * size, 3, 1.3, Cosmetics.tone(bone, 1));
		// The claw on the wrist.
		b.as("smooth").bone(ax, ay, ax + 0.5 * size, top - 1 * size, 1.5 * size, 3, 0.8, Cosmetics.tone(bone, 3));
		b.bone(ax + 0.5 * size, top - 1 * size, ax + 2 * size, top + 1.4 * size, 0.8 * size, 3, 0.5, Cosmetics.tone(bone, 4));
		String settings = "\"mirror\":true,\"pivot\":" + Cosmetics.v(0.5, 20, 3) + "," + move;
		return b.part(settings) + (more.length == 0 ? "" : "," + more[0].replace("$", settings));
	}

	static BufferedImage butterfly(int inner, int outer, int border) {
		BufferedImage i = canvas();
		Path2D upper = new Path2D.Double();
		upper.moveTo(0, 22);
		upper.curveTo(6, 6, 20, -1, 38, 1);
		upper.curveTo(45, 4, 40, 16, 34, 24);
		upper.curveTo(24, 30, 8, 28, 0, 26);
		upper.closePath();
		Path2D lower = new Path2D.Double();
		lower.moveTo(0, 23);
		lower.curveTo(12, 24, 28, 26, 29, 34);
		lower.curveTo(30, 42, 24, 43, 22, 50);
		lower.curveTo(16, 49, 4, 40, 0, 28);
		lower.closePath();
		for (Path2D wing : new Path2D[] {lower, upper}) {
			double ry = wing == upper ? 23 : 25;
			for (int py = 0; py < H * K; py++) {
				for (int px = 0; px < W * K; px++) {
					double x = (px + 0.5) / K;
					double y = (py + 0.5) / K;
					if (!wing.contains(x, y)) {
						if (wing == upper && i.getRGB(px, py) >>> 24 != 0 && wing.contains(x, y - 1.2)) {
							i.setRGB(px, py, dim(i.getRGB(px, py), 0.4));
						}
						continue;
					}
					double edge = 9;
					for (int a = 0; a < 24; a++) {
						for (double r = 0.33; r < edge; r += 0.33) {
							if (!wing.contains(x + Math.cos(a * Math.PI / 12) * r, y + Math.sin(a * Math.PI / 12) * r)) {
								edge = r;
							}
						}
					}
					double angle = Math.toDegrees(Math.atan2(y - ry, x));
					double far = Math.hypot(x, y - ry);
					double line = angle / 15 + Math.sin(far * 0.16) * 0.35;
					double vein = Math.abs(line - Math.rint(line)) * 15 * Math.PI / 180 * far;
					int c;
					double rim = 3.6 + Math.sin(angle * 0.42) * 0.9;
					if (edge < rim && far > 9) {
						double around = angle * 0.13 + 40;
						double spot = Math.hypot((Shade.floorMod(around, 1) - 0.5) * 3.1, edge - 1.9);
						c = spot < 0.85 ? Cosmetics.tone(0xF4FAFF, spot < 0.5 ? 0 : -0.7) : Cosmetics.tone(border, edge < 0.6 ? -0.6 : edge > rim - 0.5 ? 1.1 : 0.3);
					} else if (vein < 0.42 && far > 5) {
						c = Cosmetics.tone(border, vein < 0.2 ? 0.7 : 1.6);
					} else {
						// Shimmer: bright near the body, deeper toward the rim, with fine scales.
						double s = Math.clamp(far / 34 + (Shade.cloud(x * 0.22, y * 0.22, 3) - 0.5) * 0.35, 0, 1);
						double scale = Shade.floorMod(far * 1.6 + (Math.floorMod((int) Math.floor(angle * 0.8), 2)) * 0.5, 1);
						double l = (scale < 0.3 ? -0.35 : 0.12) + (vein < 1 ? -0.5 : vein > 2 ? 0.45 : 0) + (edge < rim + 0.7 ? -0.8 : 0);
						c = Cosmetics.tone(Cosmetics.mix(inner, outer, s), Math.rint(l * 5) / 5);
					}
					i.setRGB(px, py, 0xFF000000 | c);
				}
			}
		}
		return i;
	}

	static String flutter(BufferedImage picture, double size, String move) {
		Cosmetics.mat = "fur";
		return new Boxes().sheet(0.5, 27, 2.7, size / K, picture).part("\"mirror\":true,\"pivot\":[0.5,19,2.7]," + move);
	}

	/** A long cut stone: flat sides that catch the light differently, bright lines between them and something glowing inside. */
	static BufferedImage shard(double x, double y, double angle, double len, double wide, int color) {
		BufferedImage i = canvas();
		double cos = Math.cos(Math.toRadians(angle));
		double sin = Math.sin(Math.toRadians(angle));
		for (int py = 0; py < H * K; py++) {
			for (int px = 0; px < W * K; px++) {
				double dx = (px + 0.5) / K - x;
				double dy = (py + 0.5) / K - y;
				double u = (dx * cos + dy * sin) / len;
				double v = -dx * sin + dy * cos;
				double half = wide / 2 * (u < 0.28 ? u / 0.28 : (1 - u) / 0.72);
				if (u < 0 || u > 1 || Math.abs(v) > half) {
					continue;
				}
				double side = v / half;
				double l = side < -0.35 ? 1.3 : side < 0.25 ? 0.3 : -0.9;
				double cut = Math.min(Math.abs(side + 0.35), Math.abs(side - 0.25)) * half;
				l += cut < 0.24 ? 1.7 : 0;
				double cross = Math.abs(u - 0.28 - Math.abs(side) * 0.05) * len;
				l += cross < 0.24 ? 1.5 : u < 0.28 ? -0.6 : 0;
				l += half - Math.abs(v) < 0.4 ? 1.7 : 0;
				l += Math.sin((u * len + v * 0.7) * 0.8) > 0.93 ? 0.8 : 0;
				l += (Shade.cloud(dx * 0.35, dy * 0.35, 8) - 0.5) * 1.2 + (u > 0.8 ? 0.7 : 0);
				i.setRGB(px, py, 0xFF000000 | Cosmetics.tone(color, Math.rint(l * 5) / 5));
			}
		}
		return i;
	}

	static String crystals(double[][] shards, String move) {
		Boxes b = new Boxes().glow();
		for (int i = 0; i < shards.length; i++) {
			double[] s = shards[i];
			b.sheet(0.5, 32, 2.7 + i * 0.3, 0.5 / K, shard(s[0], s[1], s[2], s[3], s[4], (int) s[5]));
		}
		return b.part("\"mirror\":true,\"pivot\":[0.5,20,2.6]," + move);
	}
}
