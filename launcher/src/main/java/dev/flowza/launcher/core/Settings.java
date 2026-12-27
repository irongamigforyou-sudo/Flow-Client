package dev.flowza.launcher.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** The launcher's own settings, in settings.json inside Flow's folder. */
public final class Settings {
	static final Gson PRETTY = new GsonBuilder().setPrettyPrinting().create();
	public static final Path HOME = Path.of(System.getProperty("flow.home", Path.of(System.getProperty("user.home"), ".flowclient").toString()));

	public int theme = 0;
	/** Empty to use the theme's own accent, otherwise #rrggbb. */
	public String accent = "";
	public double corners = 14;
	public double textSize = 14;
	public String profile = "Main";
	public int memoryMb = suggestedMemory();
	public String extraJvm = "";
	public boolean fullscreen = false;
	public boolean hideWhilePlaying = true;
	/** The id of Flow's own Microsoft app. Public by design, not a secret. */
	public String microsoftAppId = "3530f5cb-1982-4f86-a09b-3cb168d90b56";
	public String relay = "";
	/** Runs the Flow server inside the launcher, for this PC only. */
	public boolean homeServer = false;
	/** Whose admin panel it is on that server. */
	public String minecraftName = "";
	/** Who played last, for showing the name and skin when the Modrinth App does the signing in. */
	public String playerName = "";
	public String playerUuid = "";

	public static Settings load() {
		Path file = HOME.resolve("settings.json");
		if (Files.exists(file)) {
			try {
				Settings s = PRETTY.fromJson(Files.readString(file), Settings.class);
				if (s != null) {
					return s;
				}
			} catch (Exception e) {
				System.err.println("Could not read settings, using defaults: " + e);
			}
		}
		return new Settings();
	}

	public void save() {
		try {
			write(HOME.resolve("settings.json"), PRETTY.toJson(this));
		} catch (IOException e) {
			System.err.println("Could not save settings: " + e);
		}
	}

	/** Replaces a file in one step, so a crash can't leave half of it. */
	static void write(Path file, String text) throws IOException {
		Files.createDirectories(file.getParent());
		Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
		Files.writeString(tmp, text);
		Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
	}

	public static int systemMemoryMb() {
		return (int) (((com.sun.management.OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean()).getTotalMemorySize() / 1048576);
	}

	/** More memory than the game needs only makes cleanup pauses longer, so this tops out at 6 GB. */
	private static int suggestedMemory() {
		int total = systemMemoryMb();
		return total >= 24000 ? 6144 : total >= 12000 ? 4096 : total >= 7000 ? 3072 : 2048;
	}
}