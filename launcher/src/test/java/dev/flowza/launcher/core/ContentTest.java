package dev.flowza.launcher.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Uses the real Modrinth service. */
class ContentTest {
	private static final Net.Progress QUIET = (what, share) -> { };

	private static Profile fresh(String name) throws IOException {
		Path dir = Settings.HOME.resolve("profiles").resolve(name);
		if (Files.exists(dir)) {
			try (var all = Files.walk(dir)) {
				for (Path p : all.sorted(java.util.Comparator.reverseOrder()).toList()) {
					Files.delete(p);
				}
			}
		}
		return Profile.create(name, "26.3");
	}

	@Test
	void searchFindsModsForTheVersion() throws Exception {
		List<Modrinth.Hit> hits = Modrinth.search("sodium", Modrinth.Kind.MOD, "26.3", 0);
		assertTrue(hits.stream().anyMatch(h -> h.title().equals("Sodium")), hits.toString());
		assertFalse(Modrinth.search("", Modrinth.Kind.SHADER, "26.3", 0).isEmpty());
	}

	@Test
	void speedPackInstallsTogglesAndExports(@TempDir Path tmp) throws Exception {
		Profile p = fresh("pack test");
		List<String> missing = Modrinth.installSpeedPack(p, QUIET);
		System.out.println("Installed " + p.items.stream().map(i -> i.title).toList() + ", missing " + missing);
		assertTrue(missing.isEmpty(), missing.toString());
		Profile.Item sodium = p.items.stream().filter(i -> i.title.equals("Sodium")).findFirst().orElseThrow();
		p.setEnabled(sodium, false);
		assertFalse(p.enabled(sodium));
		assertEquals(0, Modrinth.updateAll(p, QUIET));
		p.setEnabled(sodium, true);
		assertTrue(p.enabled(sodium));
		Path pack = tmp.resolve("flow.mrpack");
		PackExport.write(p, new Settings(), pack, QUIET);
		try (ZipFile zip = new ZipFile(pack.toFile())) {
			assertTrue(zip.getEntry("overrides/mods/flow-client.jar") != null);
			String index = new String(zip.getInputStream(zip.getEntry("modrinth.index.json")).readAllBytes());
			assertTrue(index.contains("\"minecraft\": \"26.3\"") && index.contains("sodium"), index);
		}
	}

	@Test
	void findsAndInstallsUpdates() throws Exception {
		Profile p = fresh("update test");
		var builds = Net.get("https://api.modrinth.com/v2/project/fabric-api/version?loaders=%5B%22fabric%22%5D&game_versions=%5B%2226.3%22%5D").getAsJsonArray();
		var old = builds.get(builds.size() - 1).getAsJsonObject();
		Modrinth.installVersion(p, old, Modrinth.Kind.MOD, false, new java.util.HashSet<>());
		assertTrue(Modrinth.install(p, "lithium", Modrinth.Kind.MOD));
		Profile.Item api = p.items.stream().filter(i -> i.title.equals("Fabric API")).findFirst().orElseThrow();
		p.setEnabled(api, false);
		Modrinth.Updates updates = Modrinth.check(List.copyOf(p.items), p.minecraft);
		assertEquals(Set.of(api.project), updates.builds().keySet());
		assertEquals(old.get("version_number").getAsString(), updates.numbers().get(api.project));
		assertEquals(1, Modrinth.update(p, updates, updates.builds().keySet(), QUIET));
		Profile.Item now = p.find(api.project);
		assertEquals(updates.number(api.project), now.number);
		// Still switched off, and the old file is gone.
		assertFalse(p.enabled(now));
		try (var files = Files.list(p.folder("mods"))) {
			assertEquals(1, files.filter(f -> f.getFileName().toString().startsWith("fabric-api")).count());
		}
		assertTrue(Modrinth.check(List.copyOf(p.items), p.minecraft).builds().isEmpty());
	}

	@Test
	void searchSortsAndFilters() throws Exception {
		Modrinth.Found all = Modrinth.search("", Modrinth.Kind.MOD, "26.3", Modrinth.Sort.DOWNLOADS, List.of(), 0);
		Modrinth.Found some = Modrinth.search("", Modrinth.Kind.MOD, "26.3", Modrinth.Sort.UPDATED, List.of("optimization", "utility"), 0);
		assertTrue(some.total() > 0 && some.total() < all.total());
		assertTrue(some.hits().getFirst().updated().isAfter(some.hits().getLast().updated()));
		assertTrue(all.hits().getFirst().page().startsWith("https://modrinth.com/mod/"));
	}

	@Test
	void importMatchesModsBacksUpAndLeavesTheSourceAlone(@TempDir Path other) throws Exception {
		Files.createDirectories(other.resolve("mods"));
		Files.createDirectories(other.resolve("saves/My World/region"));
		Files.writeString(other.resolve("options.txt"), "fov:0.5\n");
		Files.writeString(other.resolve("saves/My World/level.dat"), "world");
		Files.writeString(other.resolve("saves/My World/session.lock"), "x");
		Files.writeString(other.resolve("mods/homemade.jar"), "not on modrinth");
		// A Sodium build for an older version must come over as the 26.3 build.
		var old = Net.get("https://api.modrinth.com/v2/project/sodium/version?loaders=%5B%22fabric%22%5D&game_versions=%5B%2226.1%22%5D")
			.getAsJsonArray().get(0).getAsJsonObject();
		var file = Modrinth.primaryFile(old);
		Net.download(new Net.Download(file.get("url").getAsString(), other.resolve("mods/sodium-old.jar"),
			file.getAsJsonObject("hashes").get("sha512").getAsString(), 0));
		String before = listing(other);

		Profile p = fresh("import test");
		Files.writeString(p.dir().resolve("options.txt"), "fov:0.1\n");
		Files.createDirectories(p.folder("saves").resolve("My World"));
		Set<Importer.Part> parts = EnumSet.of(Importer.Part.MODS, Importer.Part.SETTINGS, Importer.Part.WORLDS);
		Importer.Result r = Importer.run(Importer.at(other), p, parts, QUIET);

		assertEquals(1, r.modsMatched());
		assertEquals(List.of("homemade.jar"), r.modsOff());
		assertTrue(Files.exists(p.folder("mods").resolve("homemade.jar.disabled")));
		assertTrue(p.items.stream().anyMatch(i -> i.title.equals("Sodium") && !i.version.equals(old.get("id").getAsString())));
		assertEquals("fov:0.5\n", Files.readString(p.dir().resolve("options.txt")));
		assertEquals("fov:0.1\n", Files.readString(r.backup().resolve("options.txt")));
		assertTrue(Files.exists(p.folder("saves").resolve("My World (2)/level.dat")));
		assertFalse(Files.exists(p.folder("saves").resolve("My World (2)/session.lock")));
		assertEquals(before, listing(other));
	}

	private static String listing(Path dir) throws IOException {
		StringBuilder s = new StringBuilder();
		try (var all = Files.walk(dir)) {
			for (Path p : all.filter(Files::isRegularFile).sorted().toList()) {
				s.append(dir.relativize(p)).append(' ').append(Net.hash(p, "SHA-1")).append(' ').append(Files.getLastModifiedTime(p)).append('\n');
			}
		}
		return s.toString();
	}

	@Test
	void unsafeNamesAreRefused() {
		assertThrows(IOException.class, () -> Modrinth.safeName("../evil.jar"));
		assertThrows(IOException.class, () -> Modrinth.safeName("a\\b.jar"));
		assertFalse(Profile.validName(".."));
		assertFalse(Profile.validName("con"));
		assertTrue(Profile.validName("SMP stuff"));
	}

	@Test
	void findsOtherClientsOnThisPc() {
		for (Importer.Source s : Importer.find()) {
			System.out.println(s.client() + " / " + s.name() + " " + s.contents());
		}
	}
}