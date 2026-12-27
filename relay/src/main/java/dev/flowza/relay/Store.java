package dev.flowza.relay;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import dev.flowza.shared.Daily;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Friends, undelivered texts, coins and cosmetics, kept in one JSON file. */
final class Store {
	private static final int MAX_INBOX = 50;
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	record Message(UUID from, String text, long time) {
	}

	record Trade(String id, UUID from, Set<String> give, Set<String> want) {
	}

	static final class User {
		String name = "?";
		Set<UUID> friends = new LinkedHashSet<>();
		Set<UUID> requests = new LinkedHashSet<>();
		List<Message> inbox = new ArrayList<>();
		int coins = Daily.START_COINS;
		Set<String> owned = new LinkedHashSet<>();
		long questDay;
		Set<String> claimed = new LinkedHashSet<>();
		List<Trade> trades = new ArrayList<>();
		boolean banned;
	}

	private final Path file;
	private final Map<UUID, User> users;

	Store(Path file) {
		this.file = file;
		Map<UUID, User> loaded = null;
		if (Files.exists(file)) {
			try {
				loaded = GSON.fromJson(Files.readString(file), new TypeToken<ConcurrentHashMap<UUID, User>>() { }.getType());
			} catch (Exception e) {
				// Starting empty here would overwrite everyone's friends on the next save.
				throw new IllegalStateException("Could not read " + file + ". Fix or move it, then start again.", e);
			}
		}
		this.users = loaded == null ? new ConcurrentHashMap<>() : loaded;
	}

	User user(UUID uuid) {
		return users.computeIfAbsent(uuid, u -> new User());
	}

	Set<Map.Entry<UUID, User>> all() {
		return users.entrySet();
	}

	UUID findByName(String name) {
		for (Map.Entry<UUID, User> e : users.entrySet()) {
			if (e.getValue().name.equalsIgnoreCase(name)) {
				return e.getKey();
			}
		}
		return null;
	}

	void leave(UUID to, Message message) {
		List<Message> inbox = user(to).inbox;
		inbox.add(message);
		if (inbox.size() > MAX_INBOX) {
			inbox.removeFirst();
		}
	}

	List<Message> takeInbox(UUID uuid) {
		List<Message> taken = user(uuid).inbox;
		user(uuid).inbox = new ArrayList<>();
		return taken;
	}

	synchronized void save() {
		try {
			Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
			Files.writeString(tmp, GSON.toJson(users));
			Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			System.err.println("Could not save " + file + ": " + e);
		}
	}
}
