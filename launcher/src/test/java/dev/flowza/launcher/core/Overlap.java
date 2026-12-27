package dev.flowza.launcher.core;

import dev.flowza.shared.Layers;
import java.util.ArrayList;
import java.util.List;

/** Finds out how much of one cosmetic is inside another. */
final class Overlap {
	/** A box and where it is. */
	record Solid(float[] from, float[] to, float[] at, float[] back, Figure.Picture picture, float[] uv) {
		/** Wings are pictures without thickness, and most of such a picture is empty. */
		boolean empty(float across, float down) {
			if (from[2] != to[2] || uv == null) {
				return false;
			}
			int x = (int) ((uv[0] + (uv[2] - uv[0]) * across) * picture.width());
			int y = (int) ((uv[1] + (uv[3] - uv[1]) * down) * picture.height());
			return picture.pixels()[y * picture.width() + x] >>> 24 < 100;
		}

		boolean has(float[] p, double margin) {
			float[] q = Figure.apply(back, p[0], p[1], p[2], 1);
			for (int i = 0; i < 3; i++) {
				if (q[i] < from[i] + margin || q[i] > to[i] - margin) {
					return false;
				}
			}
			return true;
		}
	}

	private Overlap() {
	}

	/** Turned and moved places, undone. */
	static float[] undo(float[] m) {
		float[] r = {m[0], m[4], m[8], 0, m[1], m[5], m[9], 0, m[2], m[6], m[10], 0};
		for (int i = 0; i < 3; i++) {
			r[i * 4 + 3] = -(r[i * 4] * m[3] + r[i * 4 + 1] * m[7] + r[i * 4 + 2] * m[11]);
		}
		return r;
	}

	static Solid solid(float[] from, float[] to, float[] at) {
		return new Solid(from, to, at, undo(at), null, null);
	}

	static List<Solid> solids(Cosmetic c, double ticks, Layers layers) {
		float[] place = c.type == Cosmetic.Type.PET ? Figure.move(-13, c.data.fly ? 12 : 0, -5) : Figure.identity();
		List<Solid> all = new ArrayList<>();
		for (Cosmetic.Part part : c.data.parts) {
			for (int side = 1; side >= (part.mirror ? -1 : 1); side -= 2) {
				float[] at = Figure.multiply(Figure.multiply(place, c.place(part, side < 0, layers)), Cosmetic.moved(part, side < 0, ticks));
				for (Cosmetic.Box b : part.boxes) {
					float[] o = b.origin == null ? new float[] {(b.from[0] + b.to[0]) / 2, (b.from[1] + b.to[1]) / 2, (b.from[2] + b.to[2]) / 2} : b.origin;
					float[] turn = b.rotate == null ? Figure.identity() : Figure.around(o, Figure.rotate(b.rotate[0], b.rotate[1], b.rotate[2]));
					float[] at0;
					float[] from = b.from.clone();
					float[] to = b.to.clone();
					if (side < 0) {
						// The mirror image of a turned box is the mirrored box turned the other way around y and z.
						from[0] = -b.to[0];
						to[0] = -b.from[0];
						turn = b.rotate == null ? turn : Figure.around(new float[] {-o[0], o[1], o[2]}, Figure.rotate(b.rotate[0], -b.rotate[1], -b.rotate[2]));
					}
					at0 = Figure.multiply(at, turn);
					float[] uv = b.uv == null ? null : b.uv.get(side < 0 ? "north" : "south");
					all.add(new Solid(from, to, at0, undo(at0), c.picture(), uv));
				}
			}
		}
		return all;
	}

	/** How many small cubes, half a unit wide, of a are inside b, and the other way around. */
	static int inside(List<Solid> a, List<Solid> b, double margin) {
		return count(a, b, margin) + count(b, a, margin);
	}

	private static int count(List<Solid> a, List<Solid> b, double margin) {
		int n = 0;
		for (Solid s : a) {
			int[] steps = new int[3];
			for (int i = 0; i < 3; i++) {
				steps[i] = Math.max(1, Math.round((s.to[i] - s.from[i]) * 2));
			}
			for (int x = 0; x < steps[0]; x++) {
				for (int y = 0; y < steps[1]; y++) {
					if (s.empty((x + 0.5f) / steps[0], 1 - (y + 0.5f) / steps[1])) {
						continue;
					}
					for (int z = 0; z < steps[2]; z++) {
						float[] p = Figure.apply(s.at, s.from[0] + (s.to[0] - s.from[0]) * (x + 0.5f) / steps[0],
							s.from[1] + (s.to[1] - s.from[1]) * (y + 0.5f) / steps[1], s.from[2] + (s.to[2] - s.from[2]) * (z + 0.5f) / steps[2], 1);
						for (Solid o : b) {
							if (o.has(p, margin)) {
								n++;
								break;
							}
						}
					}
				}
			}
		}
		return n;
	}
}
