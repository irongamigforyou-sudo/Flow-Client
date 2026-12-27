package dev.flowza.launcher.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.google.gson.JsonParser;
import dev.flowza.shared.Layers;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Cosmetics stay clear of the player's skin, and of its outer layer: hair, hoods, jackets and sleeves. */
class SkinFitTest {
	/** Half a unit wide each, see OverlapTest. */
	private static final int FINE = 6;
	/** Hair can be seen between the hearts above the band. */
	private static final String OPEN = "heart-crown";
	/** How far the head and its outer layer reach to each side, and up. */
	private static final float[] SIDES = {4, 4.5f};
	private static final float[] TOPS = {32, 32.5f};

	@Test
	void backItemsStayOutsideTheOuterLayer() throws IOException {
		List<Overlap.Solid> skin = List.of(box(-4.25f, 11.75f, -2.25f, 4.25f, 24.25f, 2.25f), box(-4.5f, 23.5f, -4.5f, 4.5f, 32.5f, 4.5f),
			box(3.75f, 11.75f, -2.25f, 8.25f, 24.25f, 2.25f), box(-8.25f, 11.75f, -2.25f, -3.75f, 24.25f, 2.25f));
		List<String> wrong = new ArrayList<>();
		for (Cosmetic c : all()) {
			if (c.type != Cosmetic.Type.BACK && c.type != Cosmetic.Type.WINGS) {
				continue;
			}
			// Straps go around the body on purpose.
			c.data.parts = c.data.parts.stream().filter(p -> !p.fixed).toList();
			int most = 0;
			for (int t = 0; t < 100; t += 12) {
				most = Math.max(most, Overlap.inside(Overlap.solids(c, t, Layers.ALONE), skin, 0.02));
			}
			if (most > FINE) {
				wrong.add(c.id + " " + most);
			}
		}
		assertEquals(List.of(), wrong);
	}

	@Test
	void hatsCoverTheCornersOfTheHead() throws IOException {
		List<String> wrong = new ArrayList<>();
		for (Cosmetic c : all()) {
			if (c.type != Cosmetic.Type.HAT && c.type != Cosmetic.Type.FACE) {
				continue;
			}
			List<Overlap.Solid> solids = Overlap.solids(c, 0, Layers.ALONE);
			for (float y = 24.1f; y < (c.id.equals(OPEN) ? 32.2 : 32.5); y += 0.2f) {
				for (int k = 0; k < 4; k++) {
					int x = k % 2 == 0 ? 1 : -1;
					int z = k < 2 ? 1 : -1;
					if (hit(solids, x * 4.5f, y, 0, x, 0) && hit(solids, 0, y, z * 4.5f, 0, z) && hit(solids, x * 4.5f, y, z * 3, x, 0) && hit(solids, x * 3, y, z * 4.5f, 0, z)
						&& !hit(solids, x * 4.49f, y, z * 4.49f, x, z)) {
						wrong.add(c.id + " at " + y);
						k = 4;
						y = 40;
					}
				}
			}
		}
		assertEquals(List.of(), wrong);
	}

	@Test
	void nothingFlickersOnTheHead() throws IOException {
		List<String> wrong = new ArrayList<>();
		for (Cosmetic c : all()) {
			if (c.type != Cosmetic.Type.HAT && c.type != Cosmetic.Type.FACE) {
				continue;
			}
			List<Overlap.Solid> solids = Overlap.solids(c, 0, Layers.ALONE);
			int n = 0;
			for (Overlap.Solid s : solids) {
				for (int f = 0; f < 6; f++) {
					n += flickers(solids, s, f) ? 1 : 0;
				}
			}
			if (n > 0) {
				wrong.add(c.id + " " + n);
			}
		}
		assertEquals(List.of(), wrong);
	}

	/** Whether a side of a box lies in the same place as the skin, where the two would fight over who is in front. */
	private static boolean flickers(List<Overlap.Solid> all, Overlap.Solid s, int side) {
		int axis = side / 2;
		boolean high = side % 2 == 1;
		for (int i = 1; i < 6; i++) {
			for (int k = 1; k < 6; k++) {
				float[] p = new float[3];
				p[axis] = high ? s.to()[axis] : s.from()[axis];
				int a = (axis + 1) % 3;
				int b = (axis + 2) % 3;
				p[a] = s.from()[a] + (s.to()[a] - s.from()[a]) * i / 6;
				p[b] = s.from()[b] + (s.to()[b] - s.from()[b]) * k / 6;
				float[] q = Figure.apply(s.at(), p[0], p[1], p[2], 1);
				p[axis] += high ? 0.03f : -0.03f;
				float[] out = Figure.apply(s.at(), p[0], p[1], p[2], 1);
				for (int l = 0; l < 2; l++) {
					float half = SIDES[l];
					boolean across = Math.abs(q[0]) < half && Math.abs(q[2]) < half;
					boolean beside = q[1] > 24 && q[1] < TOPS[l];
					boolean same = across && Math.abs(q[1] - TOPS[l]) < 0.03 && out[1] - q[1] > 0.029
						|| beside && Math.abs(q[2]) < half && Math.abs(Math.abs(q[0]) - half) < 0.03 && Math.abs(out[0]) - Math.abs(q[0]) > 0.029
						|| beside && Math.abs(q[0]) < half && Math.abs(Math.abs(q[2]) - half) < 0.03 && Math.abs(out[2]) - Math.abs(q[2]) > 0.029;
					if (same && all.stream().noneMatch(o -> o != s && o.has(out, 0))) {
						return true;
					}
				}
			}
		}
		return false;
	}

	private static boolean hit(List<Overlap.Solid> all, float x, float y, float z, int dx, int dz) {
		for (float far = 0; far < 4; far += 0.05f) {
			float[] p = {x + dx * far, y, z + dz * far};
			if (all.stream().anyMatch(s -> s.has(p, 0))) {
				return true;
			}
		}
		return false;
	}

	private static Overlap.Solid box(float x0, float y0, float z0, float x1, float y1, float z1) {
		return Overlap.solid(new float[] {x0, y0, z0}, new float[] {x1, y1, z1}, Figure.identity());
	}

	private static List<Cosmetic> all() throws IOException {
		return JsonParser.parseString(Files.readString(Path.of("../mod/src/main/resources/assets/flow/cosmetics.json"))).getAsJsonObject().entrySet().stream()
			.map(e -> new Cosmetic(e.getKey(), e.getValue().toString())).toList();
	}
}
