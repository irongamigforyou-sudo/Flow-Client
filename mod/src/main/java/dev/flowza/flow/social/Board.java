package dev.flowza.flow.social;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import dev.flowza.flow.FlowClient;
import dev.flowza.flow.cosmetics.Catalog;
import dev.flowza.shared.Market;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** News and shop changes from the owner. The last ones are kept, so the launcher and an offline game know them too. */
public final class Board {
	public record News(String id, String title, String text, long time) {
	}

	private static final class Saved {
		Market market = new Market();
		List<News> news = List.of();
	}

	private static final Gson GSON = new Gson();
	private static final Path FILE = Catalog.HOME.resolve("board.json");
	private static Saved saved = new Saved();

	private Board() {
	}

	private static void read(String json) {
		Saved read = GSON.fromJson(json, Saved.class);
		if (read != null && read.market != null && read.news != null) {
			saved = read;
		}
	}

	public static void load() {
		if (Files.exists(FILE)) {
			try {
				read(Files.readString(FILE));
			} catch (IOException | RuntimeException e) {
				FlowClient.LOG.warn("Could not read {}", FILE, e);
			}
		}
	}

	public static void receive(JsonObject m) {
		String newest = news().isEmpty() ? "" : news().getFirst().id;
		read(m.toString());
		if (!news().isEmpty() && !news().getFirst().id.equals(newest) && System.currentTimeMillis() - news().getFirst().time < 60_000) {
			FlowClient.phone().say("News: " + news().getFirst().title);
		}
		try {
			Files.createDirectories(FILE.getParent());
			Files.writeString(FILE, GSON.toJson(saved));
		} catch (IOException e) {
			FlowClient.LOG.warn("Could not save {}", FILE, e);
		}
	}

	public static Market market() {
		return saved.market;
	}

	public static List<News> news() {
		return saved.news;
	}
}
