package dev.flowza.launcher.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/** One setup of the game with its own version, mods, worlds and settings. */
public final class Profile {
	/** The Minecraft version the bundled Flow mod is built for. */
	public static final String FLOW_VERSION = "26.3";

	public static final class Item {
		public String project;
		public String version;
		public String file;
		public String title;
		public String icon;
		/** The version as people write it. Older profiles learn it with the first look for updates. */
		public String number;
		/** mods, resourcepacks or shaderpacks */
		public String folder = "mods";
		/** Set when another mod pulled this one in. */
		public boolean dependency;
	}

	public String name;
	public String minecraft = FLOW_VERSION;
	public boolean speedPack = true;
	public boolean speedPackInstalled;
	public List<Item> items = new ArrayList<>();
	/** Which of the launcher's own scenes to show, or -1 to let the name decide. */
	public int scene = -1;
	/** A picture of the player's own, used instead of a scene. */
	public String picture = "";
	/** The server to join right away, if any. */
	public String server = "";
	/** What was in the pack the Modrinth App got last, and when it got it. */
	public String packStamp = "";
	public long packTime;

	private static final int SCENES = 8;

	/** The number of the scene that is shown when there is no picture of your own. */
	public int sceneNumber() {
		return Math.floorMod(scene >= 0 ? scene : name.equals("Main") ? 0 : name.hashCode(), SCENES);
	}

	private static Path root() {
		return Settings.HOME.resolve("profiles");
	}

	public Path dir() {
		return root().resolve(name);
	}

	public Path folder(String folder) {
		return dir().resolve(folder);
	}

	public static boolean validName(String name) {
		return name.matches("[A-Za-z0-9][A-Za-z0-9 _-]{0,31}") && !name.endsWith(" ")
			&& !name.matches("(?i)con|prn|aux|nul|com\\d|lpt\\d");
	}

	public static List<Profile> all() throws IOException {
		List<Profile> list = new ArrayList<>();
		if (Files.isDirectory(root())) {
			try (Stream<Path> dirs = Files.list(root())) {
				for (Path dir : dirs.toList()) {
					Path file = dir.resolve("profile.json");
					if (Files.exists(file)) {
						Profile p = Settings.PRETTY.fromJson(Files.readString(file), Profile.class);
						p.name = dir.getFileName().toString();
						list.add(p);
					}
				}
			}
		}
		if (list.isEmpty()) {
			list.add(create("Main", FLOW_VERSION));
		}
		list.sort(Comparator.comparing(p -> p.name.toLowerCase()));
		return list;
	}

	public static Profile create(String name, String minecraft) throws IOException {
		if (!validName(name)) {
			throw new IOException("Use letters, numbers, spaces, dashes or underscores in the name");
		}
		Profile p = new Profile();
		p.name = name;
		p.minecraft = minecraft;
		if (Files.exists(p.dir())) {
			throw new IOException("There is already a profile called " + name);
		}
		p.save();
		return p;
	}

	public synchronized void save() throws IOException {
		Settings.write(dir().resolve("profile.json"), Settings.PRETTY.toJson(this));
	}

	public Item find(String project) {
		return items.stream().filter(i -> project.equals(i.project)).findFirst().orElse(null);
	}

	public Path path(Item item) {
		return folder(item.folder).resolve(item.file);
	}

	public boolean enabled(Item item) {
		return Files.exists(path(item));
	}

	/** The game skips files that end in .disabled. */
	public void setEnabled(Item item, boolean on) throws IOException {
		Path normal = path(item);
		Path off = normal.resolveSibling(item.file + ".disabled");
		if (on && Files.exists(off)) {
			Files.move(off, normal);
		} else if (!on && Files.exists(normal)) {
			Files.move(normal, off);
		}
	}

	public void remove(Item item) throws IOException {
		Files.deleteIfExists(path(item));
		Files.deleteIfExists(path(item).resolveSibling(item.file + ".disabled"));
		items.remove(item);
		save();
	}
}