package dev.flowza.launcher.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Installs the real Minecraft from Mojang plus Fabric, and starts it. */
public final class Game {
	private static final String MANIFEST = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";
	private static final String RUNTIMES =
		"https://launchermeta.mojang.com/v1/products/java-runtime/2ec0cc96c44e5a76b9c8b7c39df7210883d12871/all.json";
	private static final String FABRIC = "https://meta.fabricmc.net/v2/versions";
	private static final Path SHARED = Settings.HOME.resolve("shared");

	/** Who is playing. The token stays in memory and is only handed to the game itself. */
	public record Session(String name, String uuid, String token, String xuid) {
	}

	private Game() {
	}

	/** Minecraft releases that Fabric supports, newest first. */
	public static List<String> versions() throws IOException, InterruptedException {
		List<String> list = new ArrayList<>();
		for (JsonElement e : Net.get(FABRIC + "/game").getAsJsonArray()) {
			if (e.getAsJsonObject().get("stable").getAsBoolean()) {
				list.add(e.getAsJsonObject().get("version").getAsString());
			}
		}
		return list;
	}

	/** Reads a cached copy when offline, so an installed game still starts without the version servers. */
	private static JsonObject cached(Path file, Fetch fetch) throws IOException, InterruptedException {
		try {
			JsonObject fresh = fetch.get();
			Settings.write(file, fresh.toString());
			return fresh;
		} catch (IOException e) {
			if (Files.exists(file)) {
				return JsonParser.parseString(Files.readString(file)).getAsJsonObject();
			}
			throw e;
		}
	}

	private interface Fetch {
		JsonObject get() throws IOException, InterruptedException;
	}

	/** Makes sure everything is on disk, then returns the command that starts the game. */
	public static List<String> prepare(Profile profile, Settings settings, Session session, String server, Net.Progress progress)
		throws IOException, InterruptedException {
		String mc = profile.minecraft;
		if (!mc.matches("[0-9A-Za-z.\\-]+")) {
			throw new IOException("Odd Minecraft version: " + mc);
		}
		progress.update("Looking up Minecraft " + mc, -1);
		JsonObject game = cached(SHARED.resolve("versions/" + mc + ".json"), () -> {
			for (JsonElement v : Net.get(MANIFEST).getAsJsonObject().getAsJsonArray("versions")) {
				if (mc.equals(v.getAsJsonObject().get("id").getAsString())) {
					return Net.get(v.getAsJsonObject().get("url").getAsString()).getAsJsonObject();
				}
			}
			throw new IOException("Minecraft " + mc + " doesn't exist");
		});
		JsonObject fabric = cached(SHARED.resolve("versions/" + mc + "-fabric.json"), () -> {
			JsonArray loaders = Net.get(FABRIC + "/loader/" + mc).getAsJsonArray();
			if (loaders.isEmpty()) {
				throw new IOException("Fabric doesn't support Minecraft " + mc + " yet");
			}
			String loader = loaders.get(0).getAsJsonObject().getAsJsonObject("loader").get("version").getAsString();
			return Net.get(FABRIC + "/loader/" + mc + "/" + loader + "/profile/json").getAsJsonObject();
		});

		List<Net.Download> files = new ArrayList<>();
		Map<String, Path> classpath = new LinkedHashMap<>();
		Path libraries = SHARED.resolve("libraries");
		for (JsonElement e : fabric.getAsJsonArray("libraries")) {
			JsonObject lib = e.getAsJsonObject();
			String name = lib.get("name").getAsString();
			String path = mavenPath(name);
			Path to = inside(libraries, path);
			files.add(new Net.Download(lib.get("url").getAsString() + path, to, lib.has("sha1") ? lib.get("sha1").getAsString() : null,
				lib.has("size") ? lib.get("size").getAsLong() : 0));
			classpath.put(libraryKey(name), to);
		}
		for (JsonElement e : game.getAsJsonArray("libraries")) {
			JsonObject lib = e.getAsJsonObject();
			if (!allowed(lib) || !lib.has("downloads") || !lib.getAsJsonObject("downloads").has("artifact")) {
				continue;
			}
			JsonObject artifact = lib.getAsJsonObject("downloads").getAsJsonObject("artifact");
			Path to = inside(libraries, artifact.get("path").getAsString());
			// Fabric's copy of a library wins when both bring one.
			if (classpath.putIfAbsent(libraryKey(lib.get("name").getAsString()), to) == null) {
				files.add(file(artifact, to));
			}
		}
		Path client = SHARED.resolve("versions/" + mc + ".jar");
		files.add(file(game.getAsJsonObject("downloads").getAsJsonObject("client"), client));
		Net.downloadAll("Getting Minecraft " + mc, files, progress);

		Path assets = SHARED.resolve("assets");
		JsonObject indexInfo = game.getAsJsonObject("assetIndex");
		String indexId = indexInfo.get("id").getAsString();
		Path index = inside(assets, "indexes/" + indexId + ".json");
		Net.download(file(indexInfo, index));
		List<Net.Download> objects = new ArrayList<>();
		for (Map.Entry<String, JsonElement> e : JsonParser.parseString(Files.readString(index)).getAsJsonObject().getAsJsonObject("objects").entrySet()) {
			String hash = e.getValue().getAsJsonObject().get("hash").getAsString();
			String path = hash.substring(0, 2) + "/" + hash;
			objects.add(new Net.Download("https://resources.download.minecraft.net/" + path, inside(assets, "objects/" + path), hash,
				e.getValue().getAsJsonObject().get("size").getAsLong()));
		}
		Net.downloadAll("Getting sounds and languages", objects, progress);
		Path java = java(game, progress);

		if (profile.speedPack && !profile.speedPackInstalled) {
			Modrinth.installSpeedPack(profile, progress);
		}
		installFlowMod(profile);
		syncLook(profile, settings);

		progress.update("Starting", 1);
		Path natives = SHARED.resolve("natives/" + mc);
		for (String d : List.of("java", "jna", "lwjgl", "netty")) {
			Files.createDirectories(natives.resolve(d));
		}
		classpath.put("client", client);
		Map<String, String> values = new LinkedHashMap<>();
		values.put("auth_player_name", session.name);
		values.put("version_name", mc);
		values.put("game_directory", profile.dir().toString());
		values.put("assets_root", assets.toString());
		values.put("assets_index_name", indexId);
		values.put("auth_uuid", session.uuid);
		values.put("auth_access_token", session.token);
		values.put("clientid", settings.microsoftAppId);
		values.put("auth_xuid", session.xuid);
		values.put("version_type", "Flow");
		values.put("user_type", "msa");
		values.put("natives_directory", natives.toString());
		values.put("launcher_name", "flow-client");
		values.put("launcher_version", "0.1.0");
		values.put("classpath", String.join(File.pathSeparator, classpath.values().stream().map(Path::toString).toList()));
		values.put("quickPlayMultiplayer", server == null ? "" : server);

		List<String> command = new ArrayList<>();
		command.add(java.toString());
		command.addAll(memoryFlags(game, settings, values));
		command.add("-Dflow.home=" + Settings.HOME.toAbsolutePath());
		JsonObject arguments = game.getAsJsonObject("arguments");
		addArguments(command, arguments.getAsJsonArray("jvm"), values, server);
		if (fabric.has("arguments") && fabric.getAsJsonObject("arguments").has("jvm")) {
			addArguments(command, fabric.getAsJsonObject("arguments").getAsJsonArray("jvm"), values, server);
		}
		if (!settings.extraJvm.isBlank()) {
			command.addAll(List.of(settings.extraJvm.strip().split("\\s+")));
		}
		command.add(fabric.get("mainClass").getAsString());
		addArguments(command, arguments.getAsJsonArray("game"), values, server);
		if (settings.fullscreen) {
			command.add("--fullscreen");
		}
		return command;
	}

	public static Process start(Profile profile, List<String> command) throws IOException {
		Path log = profile.dir().resolve("logs/launcher.log");
		Files.createDirectories(log.getParent());
		return new ProcessBuilder(command).directory(profile.dir().toFile()).redirectErrorStream(true).redirectOutput(log.toFile()).start();
	}

	/** Mojang's own tuning for this version when it ships one, with the player's memory limit. */
	private static List<String> memoryFlags(JsonObject game, Settings settings, Map<String, String> values) {
		List<String> flags = new ArrayList<>();
		JsonObject arguments = game.getAsJsonObject("arguments");
		if (arguments.has("default-user-jvm")) {
			addArguments(flags, arguments.getAsJsonArray("default-user-jvm"), values, null);
			flags.removeIf(f -> f.startsWith("-Xmx") || f.startsWith("-Xms"));
		} else {
			flags.add("-XX:+UseG1GC");
			flags.add("-XX:MaxGCPauseMillis=50");
		}
		flags.add("-Xms" + settings.memoryMb / 2 + "M");
		flags.add("-Xmx" + settings.memoryMb + "M");
		return flags;
	}

	private static void addArguments(List<String> to, JsonArray arguments, Map<String, String> values, String server) {
		for (JsonElement e : arguments) {
			if (e.isJsonPrimitive()) {
				to.add(fill(e.getAsString(), values));
				continue;
			}
			JsonObject o = e.getAsJsonObject();
			if (allowed(o) || server != null && o.toString().contains("is_quick_play_multiplayer")) {
				JsonElement value = o.get("value");
				if (value.isJsonArray()) {
					value.getAsJsonArray().forEach(v -> to.add(fill(v.getAsString(), values)));
				} else {
					to.add(fill(value.getAsString(), values));
				}
			}
		}
	}

	private static final Pattern VALUE = Pattern.compile("\\$\\{(\\w+)}");

	private static String fill(String argument, Map<String, String> values) {
		return VALUE.matcher(argument).replaceAll(m -> Matcher.quoteReplacement(values.getOrDefault(m.group(1), "")));
	}

	/** Mojang's allow and disallow rules, as they apply to 64-bit Windows with no optional features. */
	private static boolean allowed(JsonObject o) {
		if (!o.has("rules")) {
			return true;
		}
		boolean ok = false;
		for (JsonElement e : o.getAsJsonArray("rules")) {
			JsonObject rule = e.getAsJsonObject();
			boolean match = !rule.has("features");
			if (rule.has("os")) {
				JsonObject os = rule.getAsJsonObject("os");
				match &= !os.has("name") || "windows".equals(os.get("name").getAsString());
				match &= !os.has("arch") || "x86_64".equals(os.get("arch").getAsString());
				if (os.has("versionRange")) {
					// A range with only an upper end describes Windows from before 2018, which Flow doesn't support.
					match &= os.getAsJsonObject("versionRange").has("min");
				}
				match &= !os.has("version") || Pattern.compile(os.get("version").getAsString()).matcher(System.getProperty("os.version")).find();
			}
			if (match) {
				ok = "allow".equals(rule.get("action").getAsString());
			}
		}
		return ok;
	}

	private static Net.Download file(JsonObject o, Path to) {
		return new Net.Download(o.get("url").getAsString(), to, o.get("sha1").getAsString(), o.get("size").getAsLong());
	}

	private static Path inside(Path root, String path) throws IOException {
		Path p = root.resolve(path).normalize();
		if (!p.startsWith(root)) {
			throw new IOException("Refusing a path outside the game folder: " + path);
		}
		return p;
	}

	static String mavenPath(String name) {
		String[] p = name.split(":");
		return p[0].replace('.', '/') + "/" + p[1] + "/" + p[2] + "/" + p[1] + "-" + p[2] + (p.length > 3 ? "-" + p[3] : "") + ".jar";
	}

	private static String libraryKey(String name) {
		String[] p = name.split(":");
		return p[0] + ":" + p[1] + (p.length > 3 ? ":" + p[3] : "");
	}

	/** Mojang's Java build for this version, so players never have to install one. */
	private static Path java(JsonObject game, Net.Progress progress) throws IOException, InterruptedException {
		String component = game.has("javaVersion") ? game.getAsJsonObject("javaVersion").get("component").getAsString() : "jre-legacy";
		Path root = SHARED.resolve("java").resolve(component);
		Path exe = root.resolve("bin/javaw.exe");
		Path ready = root.resolve(".flow-ready");
		if (Files.exists(ready) && Files.exists(exe)) {
			return exe;
		}
		progress.update("Getting Java", -1);
		JsonArray builds = Net.get(RUNTIMES).getAsJsonObject().getAsJsonObject("windows-x64").getAsJsonArray(component);
		if (builds == null || builds.isEmpty()) {
			throw new IOException("Mojang has no Java build called " + component);
		}
		JsonObject manifest = Net.get(builds.get(0).getAsJsonObject().getAsJsonObject("manifest").get("url").getAsString()).getAsJsonObject();
		List<Net.Download> files = new ArrayList<>();
		for (Map.Entry<String, JsonElement> e : manifest.getAsJsonObject("files").entrySet()) {
			JsonObject o = e.getValue().getAsJsonObject();
			if ("file".equals(o.get("type").getAsString())) {
				files.add(file(o.getAsJsonObject("downloads").getAsJsonObject("raw"), inside(root, e.getKey())));
			}
		}
		Net.downloadAll("Getting Java", files, progress);
		Files.writeString(ready, "");
		return exe;
	}

	/** Puts Flow's own mod into the profile, or takes it out when it doesn't fit the version. */
	public static void installFlowMod(Profile profile) throws IOException {
		Path to = profile.folder("mods").resolve("flow-client.jar");
		if (!Profile.FLOW_VERSION.equals(profile.minecraft)) {
			Files.deleteIfExists(to);
			return;
		}
		try (InputStream in = Game.class.getResourceAsStream("/flow-client.jar")) {
			if (in == null) {
				throw new IOException("This copy of the launcher is missing the Flow mod");
			}
			Files.createDirectories(to.getParent());
			Files.copy(in, to, StandardCopyOption.REPLACE_EXISTING);
		}
	}

	/** Carries the launcher's theme, scenery and Flow server into the game. Everything else in that file is left alone. */
	static void syncLook(Profile profile, Settings settings) throws IOException {
		Path file = profile.dir().resolve("config/flow-client.json");
		JsonObject o = Files.exists(file) ? JsonParser.parseString(Files.readString(file)).getAsJsonObject() : new JsonObject();
		o.addProperty("theme", settings.theme);
		o.addProperty("customAccent", settings.accent.isEmpty() ? 0 : Integer.parseInt(settings.accent.substring(1), 16));
		String relay = settings.relay.isBlank() && settings.homeServer ? HomeServer.ADDRESS : settings.relay;
		if (!relay.isBlank()) {
			o.addProperty("relay", relay);
		}
		Settings.write(file, Settings.PRETTY.toJson(o));
		Path own = profile.picture.isEmpty() ? null : Path.of(profile.picture);
		try (InputStream in = own != null && Files.isRegularFile(own) ? Files.newInputStream(own) : Game.class.getResourceAsStream("/scenes/" + profile.sceneNumber() + ".jpg")) {
			Files.copy(in, file.resolveSibling("flow-scene.img"), StandardCopyOption.REPLACE_EXISTING);
		}
	}
}