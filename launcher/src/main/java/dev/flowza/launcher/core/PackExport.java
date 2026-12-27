package dev.flowza.launcher.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Writes a profile as a .mrpack, which the Modrinth App and other launchers can open and play. */
public final class PackExport {
	private PackExport() {
	}

	public static void write(Profile profile, Settings settings, Path out, Net.Progress progress) throws IOException, InterruptedException {
		write(profile, settings, out, false, progress);
	}

	/** A pack that stays on this PC also gets the scenery, the server list and mods that Modrinth does not have. */
	static void write(Profile profile, Settings settings, Path out, boolean own, Net.Progress progress) throws IOException, InterruptedException {
		if (profile.speedPack && !profile.speedPackInstalled) {
			Modrinth.installSpeedPack(profile, progress);
		}
		Game.installFlowMod(profile);
		Game.syncLook(profile, settings);
		progress.update("Writing the pack", -1);

		JsonArray files = new JsonArray();
		List<Profile.Item> items = profile.items.stream().filter(profile::enabled).toList();
		Map<String, JsonObject> versions = Importer.versionsById(items.stream().map(i -> i.version).toList());
		for (Profile.Item item : items) {
			JsonObject version = versions.get(item.version);
			if (version == null) {
				throw new IOException("Modrinth no longer lists " + item.title);
			}
			JsonObject source = Modrinth.primaryFile(version);
			JsonObject f = new JsonObject();
			f.addProperty("path", item.folder + "/" + item.file);
			f.add("hashes", source.get("hashes"));
			JsonArray urls = new JsonArray();
			urls.add(source.get("url").getAsString());
			f.add("downloads", urls);
			f.addProperty("fileSize", source.get("size").getAsLong());
			files.add(f);
		}
		JsonObject index = new JsonObject();
		index.addProperty("formatVersion", 1);
		index.addProperty("game", "minecraft");
		index.addProperty("versionId", "0.1.0");
		index.addProperty("name", "Flow Client - " + profile.name);
		index.add("files", files);
		JsonObject needs = new JsonObject();
		needs.addProperty("minecraft", profile.minecraft);
		JsonElement loader = Net.get("https://meta.fabricmc.net/v2/versions/loader/" + profile.minecraft).getAsJsonArray().get(0);
		needs.addProperty("fabric-loader", loader.getAsJsonObject().getAsJsonObject("loader").get("version").getAsString());
		index.add("dependencies", needs);

		try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(out))) {
			zip.putNextEntry(new ZipEntry("modrinth.index.json"));
			zip.write(Settings.PRETTY.toJson(index).getBytes(java.nio.charset.StandardCharsets.UTF_8));
			zip.closeEntry();
			add(zip, profile, profile.folder("mods").resolve("flow-client.jar"));
			add(zip, profile, profile.dir().resolve("options.txt"));
			// Only Flow's own settings: other mods' config folders can hold sign-in data that must not be shared.
			add(zip, profile, profile.folder("config").resolve("flow-client.json"));
			if (own) {
				add(zip, profile, profile.folder("config").resolve("flow-scene.img"));
				add(zip, profile, profile.dir().resolve("servers.dat"));
				for (String name : extras(profile)) {
					add(zip, profile, profile.folder("mods").resolve(name));
				}
			}
		}
	}

	/** Mods that are switched on but did not come from Modrinth. */
	static List<String> extras(Profile profile) throws IOException {
		Path mods = profile.folder("mods");
		if (!Files.isDirectory(mods)) {
			return List.of();
		}
		List<String> known = profile.items.stream().map(i -> i.file).toList();
		try (var files = Files.list(mods)) {
			return files.map(f -> f.getFileName().toString()).filter(n -> n.endsWith(".jar") && !n.equals("flow-client.jar") && !known.contains(n)).sorted().toList();
		}
	}

	private static void add(ZipOutputStream zip, Profile profile, Path file) throws IOException {
		if (Files.exists(file)) {
			zip.putNextEntry(new ZipEntry("overrides/" + profile.dir().relativize(file).toString().replace('\\', '/')));
			Files.copy(file, zip);
			zip.closeEntry();
		}
	}
}