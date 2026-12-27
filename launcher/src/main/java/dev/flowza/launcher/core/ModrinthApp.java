package dev.flowza.launcher.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.ptr.PointerByReference;
import java.io.IOException;
import java.io.InputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Plays a profile through the Modrinth App, with the Minecraft account that is signed in there.
 * Flow only hands over a pack and asks that app to start it. It never looks at its accounts or changes its files.
 */
public final class ModrinthApp {
	private ModrinthApp() {
	}

	/** A Flow pack that is installed in the Modrinth App. */
	public record Found(String id, boolean current) {
	}

	private interface Sqlite extends Library {
		Sqlite LIB = Native.load("winsqlite3", Sqlite.class);

		int sqlite3_open_v2(byte[] file, PointerByReference db, int flags, Pointer vfs);

		int sqlite3_busy_timeout(Pointer db, int ms);

		int sqlite3_prepare_v2(Pointer db, byte[] sql, int bytes, PointerByReference statement, Pointer tail);

		int sqlite3_bind_text(Pointer statement, int at, byte[] text, int bytes, Pointer transientText);

		int sqlite3_step(Pointer statement);

		Pointer sqlite3_column_text(Pointer statement, int column);

		long sqlite3_column_int64(Pointer statement, int column);

		int sqlite3_finalize(Pointer statement);

		int sqlite3_close(Pointer db);
	}

	/** Where the app is, or null when it isn't installed. */
	public static Path app() {
		String local = System.getenv("LOCALAPPDATA");
		Path exe = local == null ? null : Path.of(local, "Modrinth App", "Modrinth App.exe");
		return exe != null && Files.isRegularFile(exe) ? exe : null;
	}

	public static String packName(Profile p) {
		return "Flow Client - " + p.name;
	}

	/** Finds this profile's pack in the Modrinth App, or returns null when it isn't there yet. */
	public static Found find(Profile p, Settings settings) throws IOException {
		return find(Path.of(System.getenv("APPDATA"), "ModrinthApp", "app.db"), p, settings);
	}

	static Found find(Path database, Profile p, Settings settings) throws IOException {
		if (!Files.isRegularFile(database)) {
			return null;
		}
		PointerByReference db = new PointerByReference();
		PointerByReference statement = new PointerByReference();
		try {
			// 1 opens it for reading only.
			if (Sqlite.LIB.sqlite3_open_v2(text(database.toString()), db, 1, null) != 0) {
				throw changed();
			}
			Sqlite.LIB.sqlite3_busy_timeout(db.getValue(), 3000);
			String sql = "SELECT id, created FROM instances WHERE name = ? AND install_stage = 'installed' ORDER BY created DESC LIMIT 1";
			if (Sqlite.LIB.sqlite3_prepare_v2(db.getValue(), text(sql), -1, statement, null) != 0) {
				throw changed();
			}
			// -1 makes SQLite keep its own copy of the name.
			Sqlite.LIB.sqlite3_bind_text(statement.getValue(), 1, text(packName(p)), -1, Pointer.createConstant(-1L));
			int row = Sqlite.LIB.sqlite3_step(statement.getValue());
			if (row == 101) {
				return null;
			}
			if (row != 100) {
				throw changed();
			}
			String id = Sqlite.LIB.sqlite3_column_text(statement.getValue(), 0).getString(0, "UTF-8");
			boolean current = Sqlite.LIB.sqlite3_column_int64(statement.getValue(), 1) >= p.packTime && stamp(p, settings).equals(p.packStamp);
			return new Found(id, current);
		} finally {
			if (statement.getValue() != null) {
				Sqlite.LIB.sqlite3_finalize(statement.getValue());
			}
			if (db.getValue() != null) {
				Sqlite.LIB.sqlite3_close(db.getValue());
			}
		}
	}

	private static byte[] text(String s) {
		return (s + "\0").getBytes(StandardCharsets.UTF_8);
	}

	private static IOException changed() {
		return new IOException("Flow couldn't look up its pack in the Modrinth App. You can still press Play on it there.");
	}

	/** Writes the profile as a pack and lets the Modrinth App install it. */
	public static void install(Profile p, Settings settings, Net.Progress progress) throws IOException, InterruptedException {
		Path pack = pack(p, settings, progress);
		open(pack.toString());
	}

	static Path pack(Profile p, Settings settings, Net.Progress progress) throws IOException, InterruptedException {
		Path pack = Settings.HOME.resolve("packs").resolve(packName(p) + ".mrpack");
		Files.createDirectories(pack.getParent());
		PackExport.write(p, settings, pack, true, progress);
		p.packStamp = stamp(p, settings);
		p.packTime = System.currentTimeMillis() / 1000;
		p.save();
		return pack;
	}

	public static void launch(Found pack, String server) throws IOException {
		open(link(pack.id, server));
	}

	static String link(String id, String server) {
		String link = "modrinth://launch/instance/" + URLEncoder.encode(id, StandardCharsets.UTF_8).replace("+", "%20");
		return server == null ? link : link + "?server=" + URLEncoder.encode(server, StandardCharsets.UTF_8);
	}

	/** The same thing Windows does for a pack or a link. If the app is already open, it takes over from there. */
	private static void open(String what) throws IOException {
		Path app = app();
		if (app == null) {
			throw new IOException("The Modrinth App isn't installed on this PC.");
		}
		new ProcessBuilder(app.toString(), what).directory(app.getParent().toFile())
			.redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
	}

	/** Changes whenever the installed pack would be missing something: a mod, a Flow update or the call server. */
	private static String stamp(Profile p, Settings settings) throws IOException {
		try (InputStream mod = ModrinthApp.class.getResourceAsStream("/flow-client.jar")) {
			MessageDigest hash = MessageDigest.getInstance("SHA-256");
			if (mod != null) {
				hash.update(mod.readAllBytes());
			}
			hash.update((p.minecraft + settings.relay + settings.homeServer).getBytes(StandardCharsets.UTF_8));
			for (String name : PackExport.extras(p)) {
				hash.update((name + "\n").getBytes(StandardCharsets.UTF_8));
			}
			for (String version : p.items.stream().filter(p::enabled).map(i -> i.version).sorted().toList()) {
				hash.update((version + "\n").getBytes(StandardCharsets.UTF_8));
			}
			return HexFormat.of().formatHex(hash.digest());
		} catch (java.security.NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	/** Learns who played last from the note Flow's mod leaves behind. Returns true when that is somebody new. */
	public static boolean meet(Settings settings) throws IOException, InterruptedException {
		Path note = Settings.HOME.resolve("player.json");
		if (!Files.exists(note)) {
			return false;
		}
		String name;
		String uuid;
		try {
			JsonObject player = JsonParser.parseString(Files.readString(note)).getAsJsonObject();
			name = player.get("name").getAsString();
			uuid = player.get("uuid").getAsString();
		} catch (RuntimeException e) {
			// The game may be writing it right now. It is read again the next time the window is used.
			return false;
		}
		if (!name.matches("\\w{1,16}") || !uuid.matches("[0-9a-f-]{36}") || uuid.equals(settings.playerUuid) && name.equals(settings.playerName)) {
			return false;
		}
		boolean other = !uuid.equals(settings.playerUuid);
		settings.playerName = name;
		settings.playerUuid = uuid;
		settings.save();
		if (other) {
			skin(uuid);
		}
		return true;
	}

	/** Mojang shows everybody's skin to anybody, so this needs no sign-in. */
	private static void skin(String uuid) throws InterruptedException {
		try {
			JsonObject profile = Net.get("https://sessionserver.mojang.com/session/minecraft/profile/" + uuid.replace("-", "")).getAsJsonObject();
			String value = profile.getAsJsonArray("properties").get(0).getAsJsonObject().get("value").getAsString();
			JsonObject textures = JsonParser.parseString(new String(Base64.getDecoder().decode(value), StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("textures");
			if (textures.has("SKIN")) {
				JsonObject from = textures.getAsJsonObject("SKIN");
				JsonObject skin = new JsonObject();
				skin.addProperty("state", "ACTIVE");
				skin.addProperty("url", from.get("url").getAsString());
				skin.addProperty("variant", from.has("metadata") ? "SLIM" : "CLASSIC");
				JsonArray skins = new JsonArray();
				skins.add(skin);
				JsonObject answer = new JsonObject();
				answer.add("skins", skins);
				Skin.keep(answer);
			}
		} catch (IOException | RuntimeException e) {
			System.err.println("Could not fetch the skin: " + e);
		}
	}
}
