package dev.flowza.flow.cosmetics;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.flowza.flow.FlowClient;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/** Every cosmetic this game knows: the ones that come with Flow, the ones in the online shop and your own. */
public final class Catalog {
	/** Shared by every Flow profile, next to the launcher's own files. */
	public static final Path HOME = Path.of(System.getProperty("flow.home", Path.of(System.getProperty("user.home"), ".flowclient").toString()));
	public static final Path MINE = HOME.resolve("cosmetics");
	private static final Path ONLINE = HOME.resolve("shop");

	private static final Map<String, Cosmetic> SHOP = new LinkedHashMap<>();
	private static final Map<String, Cosmetic> OWN = new LinkedHashMap<>();
	private static final Set<String> FROM_SERVER = new HashSet<>();
	private static final Deque<String> WANTED = new ArrayDeque<>();
	private static boolean owner;

	private Catalog() {
	}

	public static void load() {
		try (InputStream in = Catalog.class.getResourceAsStream("/assets/flow/cosmetics.json")) {
			JsonObject all = JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
			all.entrySet().forEach(e -> SHOP.put(e.getKey(), new Cosmetic(e.getKey(), e.getValue().toString())));
		} catch (IOException | RuntimeException e) {
			FlowClient.LOG.error("Could not read Flow's cosmetics", e);
		}
		loadOwn();
	}

	public static void loadOwn() {
		OWN.values().forEach(Cosmetic::discard);
		OWN.clear();
		if (!Files.isDirectory(MINE)) {
			return;
		}
		try (Stream<Path> files = Files.list(MINE)) {
			for (Path file : files.filter(f -> f.toString().endsWith(".json")).sorted().toList()) {
				try {
					String name = file.getFileName().toString();
					Cosmetic c = new Cosmetic(name.substring(0, name.length() - 5), Files.readString(file));
					OWN.put(c.id, c);
				} catch (IOException | RuntimeException e) {
					FlowClient.LOG.warn("Skipped {}, which is not a cosmetic", file, e);
				}
			}
		} catch (IOException e) {
			FlowClient.LOG.warn("Could not look in {}", MINE, e);
		}
	}

	public static Cosmetic get(String id) {
		Cosmetic c = OWN.get(id);
		return c != null ? c : SHOP.get(id);
	}

	public static Collection<Cosmetic> shop() {
		return SHOP.values();
	}

	public static Collection<Cosmetic> own() {
		return OWN.values();
	}

	static boolean isOwn(String id) {
		return OWN.containsKey(id);
	}

	// ---- making your own ----

	static Cosmetic saveOwn(String id, Cosmetic.Data data) throws IOException {
		Cosmetic made = new Cosmetic(id, data);
		Files.createDirectories(MINE);
		Files.writeString(MINE.resolve(id + ".json"), made.json());
		Cosmetic old = OWN.put(id, made);
		if (old != null) {
			old.discard();
		}
		return made;
	}

	static void deleteOwn(Cosmetic c) throws IOException {
		Files.deleteIfExists(MINE.resolve(c.id + ".json"));
		if (OWN.remove(c.id) != null) {
			c.discard();
		}
	}

	static String freeId(String name) {
		String base = "my-" + name.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
		base = base.substring(0, Math.min(32, base.length()));
		String id = base;
		for (int i = 2; get(id) != null; i++) {
			id = base + "-" + i;
		}
		return id;
	}

	// ---- the online shop, which the owner of the server fills ----

	/** True when the server says this player may change what everybody finds in the shop. */
	public static boolean canPublish() {
		return owner;
	}

	/** What one of your own cosmetics is called once it is in the online shop. */
	static String shopId(Cosmetic own) {
		return "shop-" + own.id.replaceFirst("^my-", "");
	}

	/** Flow's own cosmetics that are sold all year. Today's deals are picked from these. */
	static List<String> always() {
		return SHOP.values().stream().filter(c -> c.data.price > 0 && c.season == null && !FROM_SERVER.contains(c.id)).map(c -> c.id).toList();
	}

	static boolean isOnline(String id) {
		return FROM_SERVER.contains(id);
	}

	/** Handles the shop's messages and returns what to ask the server next, if anything. */
	public static JsonObject receive(JsonObject m) {
		if (m.has("items")) {
			owner = m.get("owner").getAsBoolean();
			WANTED.clear();
			Set<String> now = new HashSet<>();
			JsonArray items = m.getAsJsonArray("items");
			for (JsonElement e : items) {
				String id = e.getAsJsonObject().get("id").getAsString();
				if (!id.matches("[a-z0-9_-]{1,40}") || SHOP.containsKey(id) && !FROM_SERVER.contains(id)) {
					continue;
				}
				now.add(id);
				Path file = ONLINE.resolve(id + ".json");
				String hash = e.getAsJsonObject().get("hash").getAsString();
				try {
					if (Files.exists(file) && hash(Files.readString(file)).equals(hash)) {
						stock(id, Files.readString(file));
					} else {
						WANTED.add(id);
					}
				} catch (IOException | RuntimeException x) {
					WANTED.add(id);
				}
			}
			for (String gone : new ArrayList<>(FROM_SERVER)) {
				if (!now.contains(gone)) {
					FROM_SERVER.remove(gone);
					SHOP.remove(gone).discard();
				}
			}
		} else {
			String id = m.get("id").getAsString();
			String json = m.get("data").getAsString();
			if (id.equals(WANTED.peek())) {
				WANTED.remove();
				try {
					stock(id, json);
					Files.createDirectories(ONLINE);
					Files.writeString(ONLINE.resolve(id + ".json"), json);
				} catch (IOException | RuntimeException e) {
					FlowClient.LOG.warn("The shop sent something that is not a cosmetic: {}", id, e);
				}
			}
		}
		if (WANTED.isEmpty()) {
			return null;
		}
		JsonObject next = new JsonObject();
		next.addProperty("t", "shop.get");
		next.addProperty("id", WANTED.peek());
		return next;
	}

	private static void stock(String id, String json) {
		Cosmetic fresh = new Cosmetic(id, json);
		Cosmetic old = SHOP.put(id, fresh);
		FROM_SERVER.add(id);
		if (old != null) {
			old.discard();
		}
	}

	private static String hash(String text) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
		} catch (java.security.NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	static List<Cosmetic> ofType(Collection<Cosmetic> from, Cosmetic.Type type) {
		return from.stream().filter(c -> type == null || c.type == type).toList();
	}
}