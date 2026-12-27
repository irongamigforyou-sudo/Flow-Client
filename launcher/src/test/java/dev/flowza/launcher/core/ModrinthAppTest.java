package dev.flowza.launcher.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.ptr.PointerByReference;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Uses a made-up database, never the real app. */
class ModrinthAppTest {
	public interface Sqlite extends Library {
		int sqlite3_open(String file, PointerByReference db);

		int sqlite3_exec(Pointer db, String sql, Pointer call, Pointer with, Pointer error);

		int sqlite3_close(Pointer db);
	}

	private static void sql(Path file, String sql) {
		Sqlite lib = Native.load("winsqlite3", Sqlite.class);
		PointerByReference db = new PointerByReference();
		assertEquals(0, lib.sqlite3_open(file.toString(), db));
		assertEquals(0, lib.sqlite3_exec(db.getValue(), sql, null, null, null));
		assertEquals(0, lib.sqlite3_close(db.getValue()));
	}

	@Test
	void findsItsOwnPackAndNoticesChanges(@TempDir Path tmp) throws Exception {
		Path db = tmp.resolve("app.db");
		Settings settings = new Settings();
		Profile p = new Profile();
		p.name = "Modrinth test";
		p.speedPack = false;
		assertNull(ModrinthApp.find(db, p, settings));
		sql(db, "CREATE TABLE instances (id TEXT, name TEXT, install_stage TEXT, created INTEGER);"
			+ "INSERT INTO instances VALUES ('local:other', 'Somebody else', 'installed', 1), ('local:half', 'Flow Client - Modrinth test', 'pack_installing', 9999999999)");
		assertNull(ModrinthApp.find(db, p, settings));

		Files.createDirectories(p.folder("mods"));
		Files.writeString(p.folder("mods").resolve("homemade.jar"), "mine");
		Path pack = ModrinthApp.pack(p, settings, (what, share) -> { });
		try (ZipFile zip = new ZipFile(pack.toFile())) {
			for (String name : new String[] {"mods/flow-client.jar", "mods/homemade.jar", "config/flow-client.json", "config/flow-scene.img"}) {
				assertTrue(zip.getEntry("overrides/" + name) != null, name);
			}
		}
		sql(db, "INSERT INTO instances VALUES ('local:old', 'Flow Client - Modrinth test', 'installed', " + (p.packTime - 60) + ")");
		assertEquals(new ModrinthApp.Found("local:old", false), ModrinthApp.find(db, p, settings));
		sql(db, "INSERT INTO instances VALUES ('local:new', 'Flow Client - Modrinth test', 'installed', " + (p.packTime + 5) + ")");
		assertEquals(new ModrinthApp.Found("local:new", true), ModrinthApp.find(db, p, settings));
		Files.delete(p.folder("mods").resolve("homemade.jar"));
		assertFalse(ModrinthApp.find(db, p, settings).current());
	}

	@Test
	void linksAreSafe() {
		assertEquals("modrinth://launch/instance/local%3Aab-1", ModrinthApp.link("local:ab-1", null));
		assertEquals("modrinth://launch/instance/legacy%3AMy%20pack?server=play.example.net%3A25565", ModrinthApp.link("legacy:My pack", "play.example.net:25565"));
	}

	@Test
	void learnsWhoPlayed() throws Exception {
		assertTrue(Settings.HOME.endsWith("test-home"));
		Path note = Settings.HOME.resolve("player.json");
		Settings settings = new Settings();
		// Mojang's own public account, so there is a real skin to fetch.
		settings.playerUuid = "853c80ef-3c37-49fd-aa49-938b674adae6";
		Files.createDirectories(Settings.HOME);
		Files.writeString(note, "{\"name\":\"jeb_\",\"uuid\":\"853c80ef-3c37-49fd-aa49-938b674adae6\"}");
		assertTrue(ModrinthApp.meet(settings));
		assertEquals("jeb_", settings.playerName);
		assertFalse(ModrinthApp.meet(settings));
		Files.writeString(note, "{\"name\":");
		assertFalse(ModrinthApp.meet(settings));
		Files.delete(note);
	}
}
