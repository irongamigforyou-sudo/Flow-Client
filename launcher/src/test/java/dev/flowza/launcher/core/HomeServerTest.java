package dev.flowza.launcher.core;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.Socket;
import java.nio.file.Files;
import java.util.List;
import org.junit.jupiter.api.Test;

class HomeServerTest {
	private static void connect() throws IOException {
		new Socket("127.0.0.1", Integer.getInteger("flow.port")).close();
	}

	@Test
	void serverStartsAndStops() throws Exception {
		Settings settings = new Settings();
		settings.homeServer = true;
		boolean[] failed = new boolean[1];
		HomeServer.apply(settings, () -> failed[0] = true);
		Thread.sleep(1500);
		assertFalse(failed[0]);
		connect();
		HomeServer.stop();
		assertThrows(IOException.class, HomeServerTest::connect);
	}

	@Test
	void theGameGetsTheLookAndTheServer() throws Exception {
		Settings settings = new Settings();
		settings.homeServer = true;
		settings.theme = 2;
		Profile p = new Profile();
		p.name = "Look test";
		Game.syncLook(p, settings);
		var o = JsonParser.parseString(Files.readString(p.dir().resolve("config/flow-client.json"))).getAsJsonObject();
		assertTrue(o.get("relay").getAsString().equals(HomeServer.ADDRESS) && o.get("theme").getAsInt() == 2);
		assertTrue(Files.size(p.dir().resolve("config/flow-scene.img")) > 10_000);
	}

	@Test
	void theShopSellsWhatTheGameSells() throws Exception {
		// Starts with a full purse. The home here is only the test's own folder.
		assertTrue(Settings.HOME.endsWith("test-home"));
		Files.deleteIfExists(Settings.HOME.resolve("wardrobe.json"));
		Wardrobe w = new Wardrobe();
		List<Cosmetic> deals = w.today();
		assertTrue(deals.size() == 3 && deals.stream().allMatch(c -> c.season == null && w.price(c) < c.data.price));
		Cosmetic cheap = w.shop().stream().filter(c -> !w.owns(c) && w.price(c) <= w.coins()).findFirst().orElseThrow();
		int before = w.coins();
		assertTrue(w.buy(cheap));
		w.wear(cheap, true);
		Wardrobe again = new Wardrobe();
		assertTrue(again.owns(cheap) && again.wears(cheap) && again.coins() == before - w.price(cheap));
		assertTrue(Files.readString(Settings.HOME.resolve("wardrobe.json")).contains("pending"));
	}
}
