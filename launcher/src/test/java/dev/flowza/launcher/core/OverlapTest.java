package dev.flowza.launcher.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import dev.flowza.shared.Layers;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Any two cosmetics can be worn together without cutting through each other, with a cape or without. */
class OverlapTest {
	/** A few corners touching inside another shape can't be seen. Half a unit wide each. */
	private static final int FINE = 12;
	/** What touches on purpose: a red nose sits over a mustache or a bandana, for example. */
	private static final List<String> MEANT = List.of("mustache+antlers", "bandana+antlers");

	@Test
	void everythingFitsTogether() throws IOException {
		// Straight from the file, so that the ones of other seasons are in it too.
		List<Cosmetic> all = JsonParser.parseString(Files.readString(Path.of("../mod/src/main/resources/assets/flow/cosmetics.json"))).getAsJsonObject().entrySet().stream()
			.map(e -> new Cosmetic(e.getKey(), e.getValue().toString())).filter(c -> c.type != Cosmetic.Type.AURA && c.type != Cosmetic.Type.CAPE).toList();
		assertTrue(all.size() > 40);
		List<Overlap.Solid> cape = List.of(Overlap.solid(new float[] {-5, 8, 2.1f}, new float[] {5, 24, 3.1f},
			Figure.around(new float[] {0, Layers.COLLAR_Y, Layers.COLLAR_Z}, Figure.rotate(-Layers.LEAN, 0, 0))));
		List<Overlap.Solid> head = List.of(Overlap.solid(new float[] {-4, 24, -4}, new float[] {4, 32, 4}, Figure.identity()));
		List<String> wrong = new ArrayList<>();
		for (int withCape = 0; withCape < 2; withCape++) {
			for (int i = 0; i < all.size(); i++) {
				Cosmetic a = all.get(i);
				boolean behind = a.type == Cosmetic.Type.BACK || a.type == Cosmetic.Type.WINGS;
				note(wrong, a.id + "+cape", withCape == 0 ? 0 : most(a, null, true, cape));
				note(wrong, a.id + "+head" + withCape, behind ? most(a, null, withCape == 1, head) : 0);
				for (Cosmetic b : all.subList(i + 1, all.size())) {
					if (a.type != b.type) {
						note(wrong, a.id + "+" + b.id + (withCape == 1 ? "+cape" : ""), most(a, b, withCape == 1, null));
					}
				}
			}
		}
		wrong.forEach(System.out::println);
		assertEquals(List.of(), wrong);
	}

	private static void note(List<String> wrong, String what, int much) {
		if (much > FINE && MEANT.stream().noneMatch(what::startsWith)) {
			wrong.add(what + " " + much);
		}
	}

	private static int most(Cosmetic a, Cosmetic b, boolean cape, List<Overlap.Solid> other) {
		Layers layers = Cosmetic.layers(b == null ? List.of(a) : List.of(a, b), cape, false);
		int most = 0;
		// Wings at their widest and at their narrowest, and some moments in between.
		for (int t = 0; t < 100; t += 12) {
			most = Math.max(most, Overlap.inside(Overlap.solids(a, t, layers), other == null ? Overlap.solids(b, t, layers) : other, 0.05));
		}
		return most;
	}
}
