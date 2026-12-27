package dev.flowza.relay;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Stream;

/** The cosmetics the owner has added to everybody's shop, one JSON file each. */
final class Shop {
	private static final int MAX_ITEMS = 300;
	private final Path folder;
	private final String owner;
	private final Map<String, String> items = new TreeMap<>();
	private final Map<String, String> hashes = new TreeMap<>();

	Shop(Path folder, String owner) {
		this.folder = folder;
		this.owner = owner.strip();
		if (Files.isDirectory(folder)) {
			try (Stream<Path> files = Files.list(folder)) {
				for (Path file : (Iterable<Path>) files::iterator) {
					String name = file.getFileName().toString();
					if (name.endsWith(".json") && isId(name.substring(0, name.length() - 5))) {
						put(name.substring(0, name.length() - 5), Files.readString(file));
					}
				}
			} catch (IOException e) {
				throw new IllegalStateException("Could not read the shop in " + folder, e);
			}
		}
	}

	static boolean isId(String id) {
		return id.matches("[a-z0-9_-]{1,40}");
	}

	/** The owner is set by UUID or by Minecraft name, which Mojang has already confirmed at this point. */
	boolean isOwner(UUID uuid, String name) {
		return uuid.toString().equalsIgnoreCase(owner) || name.equalsIgnoreCase(owner);
	}

	String data(String id) {
		return items.get(id);
	}

	java.util.Set<String> ids() {
		return items.keySet();
	}

	private void put(String id, String data) {
		items.put(id, data);
		try {
			hashes.put(id, HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data.getBytes(StandardCharsets.UTF_8))));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	JsonObject list(UUID to, String name) {
		JsonObject out = Relay.msg("shop");
		out.addProperty("owner", isOwner(to, name));
		JsonArray list = new JsonArray();
		hashes.forEach((id, hash) -> {
			JsonObject item = new JsonObject();
			item.addProperty("id", id);
			item.addProperty("hash", hash);
			list.add(item);
		});
		out.add("items", list);
		return out;
	}

	JsonObject item(String id) {
		String data = items.get(id);
		if (data == null) {
			JsonObject out = Relay.msg("error");
			out.addProperty("text", "That isn't in the shop anymore.");
			return out;
		}
		JsonObject out = Relay.msg("shop");
		out.addProperty("id", id);
		out.addProperty("data", data);
		return out;
	}

	/** Returns what went wrong, or null. */
	String publish(String id, String data) {
		if (!isId(id) || !JsonParser.parseString(data).getAsJsonObject().has("type")) {
			return "That isn't a cosmetic.";
		}
		if (items.size() >= MAX_ITEMS && !items.containsKey(id)) {
			return "The shop is full.";
		}
		try {
			Files.createDirectories(folder);
			Files.writeString(folder.resolve(id + ".json"), data);
		} catch (IOException e) {
			return "The shop could not save it.";
		}
		put(id, data);
		return null;
	}

	String remove(String id) {
		if (items.remove(id) == null) {
			return "That isn't in the shop.";
		}
		hashes.remove(id);
		try {
			Files.deleteIfExists(folder.resolve(id + ".json"));
		} catch (IOException e) {
			return "The shop could not delete it.";
		}
		return null;
	}
}