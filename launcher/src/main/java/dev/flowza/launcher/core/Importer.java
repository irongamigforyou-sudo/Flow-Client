package dev.flowza.launcher.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/** Copies things over from other clients. Their folders are only ever read. */
public final class Importer {
	public enum Part {
		MODS("Mods"), SETTINGS("Controls and video settings"), SERVERS("Server list"), CONFIGS("Mod settings"),
		RESOURCE_PACKS("Resource packs"), SHADERS("Shaders"), WORLDS("Worlds"), SCREENSHOTS("Screenshots");

		public final String label;

		Part(String label) {
			this.label = label;
		}
	}

	public record Source(String client, String name, Path dir) {
		/** What this folder actually has, with a count where that helps. */
		public Map<Part, Integer> contents() {
			Map<Part, Integer> found = new LinkedHashMap<>();
			put(found, Part.MODS, jars(dir.resolve("mods")).size());
			put(found, Part.SETTINGS, Files.exists(dir.resolve("options.txt")) ? 1 : 0);
			put(found, Part.SERVERS, Files.exists(dir.resolve("servers.dat")) ? 1 : 0);
			put(found, Part.CONFIGS, children(dir.resolve("config")).size());
			put(found, Part.RESOURCE_PACKS, children(dir.resolve("resourcepacks")).size());
			put(found, Part.SHADERS, children(dir.resolve("shaderpacks")).size());
			put(found, Part.WORLDS, (int) children(dir.resolve("saves")).stream().filter(Files::isDirectory).count());
			put(found, Part.SCREENSHOTS, children(dir.resolve("screenshots")).size());
			return found;
		}

		private static void put(Map<Part, Integer> map, Part part, int count) {
			if (count > 0) {
				map.put(part, count);
			}
		}
	}

	/** What happened, in the player's terms. */
	public record Result(int modsMatched, List<String> modsOff, List<String> done, Path backup) {
	}

	private Importer() {
	}

	public static List<Source> find() {
		Path home = Path.of(System.getProperty("user.home"));
		String appData = System.getenv("APPDATA");
		Path roaming = appData == null ? home.resolve("AppData/Roaming") : Path.of(appData);
		List<Source> list = new ArrayList<>();
		add(list, "Minecraft Launcher", "Minecraft", roaming.resolve(".minecraft"));
		each(list, "Modrinth App", roaming.resolve("ModrinthApp/profiles"), "");
		each(list, "Prism Launcher", roaming.resolve("PrismLauncher/instances"), ".minecraft");
		each(list, "Prism Launcher", roaming.resolve("PrismLauncher/instances"), "minecraft");
		each(list, "MultiMC", roaming.resolve("MultiMC/instances"), ".minecraft");
		each(list, "CurseForge", home.resolve("curseforge/minecraft/Instances"), "");
		each(list, "Lunar Client", home.resolve(".lunarclient/offline"), "");
		each(list, "Feather", roaming.resolve(".feather/user-profiles"), "");
		each(list, "GDLauncher", roaming.resolve("gdlauncher_carbon/data/instances"), "instance");
		return list;
	}

	private static void each(List<Source> list, String client, Path root, String inner) {
		for (Path dir : children(root)) {
			add(list, client, dir.getFileName().toString(), inner.isEmpty() ? dir : dir.resolve(inner));
		}
	}

	public static Source at(Path dir) {
		return new Source("Chosen folder", dir.getFileName().toString(), dir);
	}

	private static void add(List<Source> list, String client, String name, Path dir) {
		Source s = new Source(client, name, dir);
		if (Files.isDirectory(dir) && !s.contents().isEmpty()) {
			list.add(s);
		}
	}

	private static List<Path> children(Path dir) {
		if (!Files.isDirectory(dir)) {
			return List.of();
		}
		try (Stream<Path> s = Files.list(dir)) {
			return s.sorted().toList();
		} catch (IOException e) {
			return List.of();
		}
	}

	private static List<Path> jars(Path mods) {
		return children(mods).stream().filter(p -> p.toString().endsWith(".jar")).toList();
	}

	public static Result run(Source from, Profile to, Set<Part> parts, Net.Progress progress) throws IOException, InterruptedException {
		if (from.dir.toRealPath().equals(to.dir().toRealPath())) {
			throw new IOException("That is this profile's own folder");
		}
		Path backup = to.dir().resolve("backups/before-import-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss")));
		List<String> done = new ArrayList<>();
		List<String> off = new ArrayList<>();
		int matched = 0;
		int i = 0;
		for (Part part : EnumSet.copyOf(parts)) {
			progress.update("Copying: " + part.label, i++ / (double) parts.size());
			switch (part) {
				case MODS -> {
					matched = mods(from, to, off, progress);
				}
				case SETTINGS -> file(from, to, "options.txt", backup);
				case SERVERS -> file(from, to, "servers.dat", backup);
				case CONFIGS -> tree(from.dir.resolve("config"), to.folder("config"), backup.resolve("config"));
				case RESOURCE_PACKS -> tree(from.dir.resolve("resourcepacks"), to.folder("resourcepacks"), backup.resolve("resourcepacks"));
				case SHADERS -> tree(from.dir.resolve("shaderpacks"), to.folder("shaderpacks"), backup.resolve("shaderpacks"));
				case SCREENSHOTS -> tree(from.dir.resolve("screenshots"), to.folder("screenshots"), backup.resolve("screenshots"));
				case WORLDS -> worlds(from, to);
			}
			done.add(part.label);
		}
		return new Result(matched, off, done, Files.exists(backup) ? backup : null);
	}

	/**
	 * Mods are matched on Modrinth by their contents and installed in the build for this profile's version.
	 * Anything Modrinth doesn't know is copied but left switched off, since the wrong build can stop the game.
	 */
	private static int mods(Source from, Profile to, List<String> off, Net.Progress progress) throws IOException, InterruptedException {
		List<Path> jars = jars(from.dir.resolve("mods"));
		if (jars.isEmpty()) {
			return 0;
		}
		progress.update("Recognizing " + jars.size() + " mods", -1);
		Map<String, Path> byHash = new LinkedHashMap<>();
		for (Path jar : jars) {
			byHash.put(Net.hash(jar, "SHA-512"), jar);
		}
		JsonObject builds = Modrinth.buildsFor(List.copyOf(byHash.keySet()), to.minecraft);
		int matched = 0;
		int i = 0;
		Set<String> seen = new HashSet<>();
		for (Map.Entry<String, Path> e : byHash.entrySet()) {
			String file = e.getValue().getFileName().toString();
			progress.update("Mods: " + file, i++ / (double) byHash.size());
			if (file.equals("flow-client.jar")) {
				continue;
			}
			JsonObject build = builds.getAsJsonObject(e.getKey());
			if (build != null) {
				Modrinth.installVersion(to, build, Modrinth.Kind.MOD, false, seen);
				matched++;
			} else {
				Path target = to.folder("mods").resolve(file + ".disabled");
				Files.createDirectories(target.getParent());
				if (!Files.exists(target)) {
					Files.copy(e.getValue(), target);
				}
				off.add(file);
			}
		}
		to.save();
		return matched;
	}

	private static void file(Source from, Profile to, String name, Path backup) throws IOException {
		Path source = from.dir.resolve(name);
		if (Files.exists(source)) {
			copy(source, to.dir().resolve(name), backup.resolve(name));
		}
	}

	/** Keeps the profile's old copy in the backup folder whenever a file would be replaced. */
	private static void copy(Path source, Path target, Path backup) throws IOException {
		Files.createDirectories(target.getParent());
		if (Files.exists(target)) {
			if (Files.mismatch(source, target) == -1) {
				return;
			}
			Files.createDirectories(backup.getParent());
			Files.copy(target, backup, StandardCopyOption.REPLACE_EXISTING);
		}
		Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
	}

	private static void tree(Path source, Path target, Path backup) throws IOException {
		if (!Files.isDirectory(source)) {
			return;
		}
		Files.walkFileTree(source, new SimpleFileVisitor<>() {
			@Override
			public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
				String relative = source.relativize(file).toString();
				// Flow's own settings in this profile are newer than anything being imported.
				if (attributes.isRegularFile() && !relative.equals("flow-client.json")) {
					copy(file, target.resolve(relative), backup.resolve(relative));
				}
				return FileVisitResult.CONTINUE;
			}
		});
	}

	private static void worlds(Source from, Profile to) throws IOException {
		for (Path world : children(from.dir.resolve("saves"))) {
			if (!Files.isDirectory(world)) {
				continue;
			}
			// Never merge into an existing world; bring the copy in next to it instead.
			String name = world.getFileName().toString();
			Path target = to.folder("saves").resolve(name);
			for (int n = 2; Files.exists(target); n++) {
				target = to.folder("saves").resolve(name + " (" + n + ")");
			}
			Path copyTo = target;
			Files.walkFileTree(world, new SimpleFileVisitor<>() {
				@Override
				public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
					if (attributes.isRegularFile() && !file.getFileName().toString().equals("session.lock")) {
						Path out = copyTo.resolve(world.relativize(file).toString());
						Files.createDirectories(out.getParent());
						Files.copy(file, out);
					}
					return FileVisitResult.CONTINUE;
				}
			});
		}
	}

	/** Titles for the mods the export writes out, by version id. */
	static Map<String, JsonObject> versionsById(List<String> ids) throws IOException, InterruptedException {
		Map<String, JsonObject> map = new HashMap<>();
		JsonArray versions = Modrinth.versions(ids);
		for (JsonElement v : versions) {
			map.put(v.getAsJsonObject().get("id").getAsString(), v.getAsJsonObject());
		}
		return map;
	}
}