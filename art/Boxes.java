import java.util.ArrayList;
import java.util.List;

/** Builds a part of a model out of boxes. The faces are painted later, when the whole model is known. */
class Boxes {
	private static int parts;

	private final List<String> list = new ArrayList<>();
	private final List<Shade.Cube> made = new ArrayList<>();
	private double[] rotate;
	private double[] origin;
	private Shade.Paint ink;
	private boolean glow;

	Boxes box(double x0, double y0, double z0, double x1, double y1, double z1, int color) {
		Shade.Cube c = new Shade.Cube(new double[] {x0, y0, z0}, new double[] {x1, y1, z1});
		c.rotate = rotate;
		c.origin = origin;
		c.color = color;
		c.mat = Cosmetics.mat;
		c.glow = glow;
		c.paint = ink;
		made.add(c);
		Cosmetics.cubes.add(c);
		return put(x0, y0, z0, x1, y1, z1, "#" + (Cosmetics.cubes.size() - 1) + "#");
	}

	private Boxes put(double x0, double y0, double z0, double x1, double y1, double z1, String uv) {
		list.add("{\"from\":" + Cosmetics.v(x0, y0, z0) + ",\"to\":" + Cosmetics.v(x1, y1, z1) + ",\"uv\":{" + uv + "}"
			+ (rotate == null ? "" : ",\"rotate\":" + Cosmetics.v(rotate) + ",\"origin\":" + Cosmetics.v(origin)) + (glow ? ",\"glow\":true" : "") + "}");
		return this;
	}

	/** A picture without thickness, seen from the front and the back. Its left edge is the one closest to the middle. */
	Boxes sheet(double x, double top, double z, double size, java.awt.image.BufferedImage picture) {
		int[] at = Cosmetics.keep(picture);
		String south = at[0] + "," + at[1] + "," + (at[0] + at[2]) + "," + (at[1] + at[3]);
		String north = (at[0] + at[2]) + "," + at[1] + "," + at[0] + "," + (at[1] + at[3]);
		return put(x, top - at[3] * size, z, x + at[2] * size, top, z, "\"north\":[@" + north + "@],\"south\":[@" + south + "@]");
	}

	interface Shape {
		double half(double y);
	}

	/** A flat thing with a curved outline, cut into rows from the bottom up. */
	Boxes rows(double y0, double y1, double step, double z0, double z1, int color, Shape shape) {
		int n = (int) Math.round((y1 - y0) / step);
		for (int i = 0; i < n; i++) {
			double a = y0 + (y1 - y0) * i / n;
			double b = y0 + (y1 - y0) * (i + 1) / n;
			double half = shape.half((a + b) / 2);
			if (half > 0.05) {
				box(-half, a, z0, half, b, z1, color);
			}
		}
		return this;
	}

	/** A square seen from above with its corners cut, which fits around a head. */
	Boxes hug(double half, double cut, double y0, double y1, int color) {
		box(-half + cut, y0, -half, half - cut, y1, half, color);
		box(half - cut, y0, -half + cut, half, y1, half - cut, color);
		return box(-half, y0, -half + cut, -half + cut, y1, half - cut, color);
	}

	/** A box without sharp edges. */
	Boxes puff(double x0, double y0, double z0, double x1, double y1, double z1, double c, int color) {
		box(x0, y0 + c, z0 + c, x1, y1 - c, z1 - c, color);
		box(x0 + c, y0, z0 + c, x1 - c, y1, z1 - c, color);
		return box(x0 + c, y0 + c, z0, x1 - c, y1 - c, z1, color);
	}

	/** A bent rod through these points, getting thinner or thicker on the way. */
	Boxes rod(double[][] at, double thick0, double thick1, double z, double deep, int color) {
		for (int i = 0; i + 1 < at.length; i++) {
			double t = i / Math.max(1.0, at.length - 2);
			double thick = thick0 + (thick1 - thick0) * t;
			bone(at[i][0], at[i][1], at[i + 1][0], at[i + 1][1], thick, z, deep * thick / thick0, color);
		}
		return this;
	}

	/** Something round seen from above, made of strips. More steps make it rounder. */
	Boxes round(double cx, double cz, double rx, double rz, double y0, double y1, int steps, int color) {
		double[] cut = new double[steps + 2];
		for (int i = 0; i <= steps; i++) {
			cut[i + 1] = rx * Math.sin(Math.PI / 2 * (i + 0.72) / (steps + 0.72));
		}
		for (int i = 0; i <= steps; i++) {
			double mid = i == 0 ? 0 : (cut[i] + cut[i + 1]) / 2;
			double deep = rz * Math.sqrt(1 - mid * mid / (rx * rx));
			if (i == 0) {
				box(cx - cut[1], y0, cz - rz, cx + cut[1], y1, cz + rz, color);
			} else {
				box(cx + cut[i], y0, cz - deep, cx + cut[i + 1], y1, cz + deep, color);
				box(cx - cut[i + 1], y0, cz - deep, cx - cut[i], y1, cz + deep, color);
			}
		}
		return this;
	}

	Boxes round(double r, double y0, double y1, int steps, int color) {
		return round(0, 0, r, r, y0, y1, steps, color);
	}

	/** Round layers on top of each other, from one size to another. Bulge above 0 curves outward like a dome. */
	Boxes tower(double r0, double r1, double y0, double y1, double bulge, int layers, int steps, int color) {
		for (int i = 0; i < layers; i++) {
			double t = (i + 0.35) / (layers - 0.3);
			double r = r0 + (r1 - r0) * (bulge > 0 ? Math.pow(t, 1 + bulge) : t);
			round(r, y0 + (y1 - y0) * i / layers, y0 + (y1 - y0) * (i + 1) / layers, steps, color);
		}
		return this;
	}

	Boxes ball(double cx, double cy, double cz, double r, int layers, int color) {
		for (int i = 0; i < layers; i++) {
			double y0 = -r + 2 * r * i / layers;
			double y1 = y0 + 2 * r / layers;
			double mid = (y0 + y1) / 2;
			double at = Math.sqrt(r * r - mid * mid);
			round(cx, cz, at, at, cy + y0, cy + y1, r < 1 ? 1 : 2, color);
		}
		return this;
	}

	/** A thin beam between two points seen from the front or the back. */
	Boxes bone(double x0, double y0, double x1, double y1, double thick, double z, double deep, int color) {
		double[] r = rotate;
		double[] o = origin;
		double far = Math.hypot(x1 - x0, y1 - y0);
		turn(0, 0, Math.toDegrees(Math.atan2(y1 - y0, x1 - x0)), x0, y0, z);
		box(x0 - thick / 3, y0 - thick / 2, z - deep / 2, x0 + far + thick / 3, y0 + thick / 2, z + deep / 2, color);
		rotate = r;
		origin = o;
		return this;
	}

	/** Everything added next is turned around the given point. */
	Boxes turn(double rx, double ry, double rz, double ox, double oy, double oz) {
		rotate = new double[] {rx, ry, rz};
		origin = new double[] {ox, oy, oz};
		return this;
	}

	/** Everything added next gets its color from where it is. Null goes back to plain colors. */
	Boxes ink(Shade.Paint paint) {
		ink = paint;
		return this;
	}

	Boxes glow() {
		glow = true;
		return this;
	}

	Boxes dull() {
		glow = false;
		return this;
	}

	Boxes as(String material) {
		Cosmetics.mat = material;
		return this;
	}

	Boxes plain() {
		rotate = null;
		origin = null;
		ink = null;
		glow = false;
		return this;
	}

	String part(String settings) {
		int id = parts++;
		for (Shade.Cube c : made) {
			c.part = id;
			c.mirror = settings.contains("\"mirror\":true");
			c.moves = settings.contains("\"move\":");
		}
		return "{" + settings + (settings.isEmpty() ? "" : ",") + "\"boxes\":[" + String.join(",", list) + "]}";
	}
}
