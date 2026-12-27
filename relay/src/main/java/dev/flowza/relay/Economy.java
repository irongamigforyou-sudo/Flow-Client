package dev.flowza.relay;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.flowza.shared.Daily;
import dev.flowza.shared.Market;
import dev.flowza.shared.Season;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/** Coins, what everybody owns, gifts, trades, news and the owner's controls. Called with the relay's lock held. */
final class Economy {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final int MAX_NEWS = 20;
	private static final int MAX_TRADES = 20;
	private static final int MAX_COINS = 10_000_000;

	record News(String id, String title, String text, long time) {
	}

	private static final class Board {
		Market market = new Market();
		List<News> news = new ArrayList<>();
	}

	private record Item(int price, Season season) {
	}

	private final Relay relay;
	private final Store store;
	private final Shop shop;
	private final Path file;
	private final Map<String, Item> builtIn = new TreeMap<>();
	private Board board = new Board();

	Economy(Relay relay, Store store, Shop shop, Path file) {
		this.relay = relay;
		this.store = store;
		this.shop = shop;
		this.file = file;
		try (InputStream in = Economy.class.getResourceAsStream("/cosmetics.json")) {
			JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject().entrySet()
				.forEach(e -> builtIn.put(e.getKey(), item(e.getValue().getAsJsonObject())));
			if (Files.exists(file)) {
				board = GSON.fromJson(Files.readString(file), Board.class);
			}
		} catch (IOException e) {
			throw new IllegalStateException("Could not read the shop's prices or " + file, e);
		}
	}

	private static Item item(JsonObject o) {
		return new Item(o.has("price") ? o.get("price").getAsInt() : 0, Season.of(o.has("season") ? o.get("season").getAsString() : null));
	}

	private void saveBoard() {
		try {
			Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
			Files.writeString(tmp, GSON.toJson(board));
			Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			System.err.println("Could not save " + file + ": " + e);
		}
	}

	private Item find(String id) {
		Item own = builtIn.get(id);
		if (own != null) {
			return own;
		}
		String data = shop.data(id);
		return data == null ? null : item(JsonParser.parseString(data).getAsJsonObject());
	}

	private boolean deal(String id) {
		List<String> sold = builtIn.entrySet().stream().filter(e -> e.getValue().price > 0 && e.getValue().season == null).map(Map.Entry::getKey).toList();
		return Daily.deals(sold, Daily.today()).contains(id);
	}

	boolean owns(UUID who, String id) {
		Item item = find(id);
		return item != null && (item.price == 0 || store.user(who).owned.contains(id));
	}

	void own(UUID who, String id) {
		store.user(who).owned.add(id);
		store.save();
		sendWallet(who);
	}

	// ---- what phones are told ----

	void welcome(Relay.Session s) {
		sendWallet(s.uuid);
		Relay.send(s, boardMessage());
	}

	private JsonObject boardMessage() {
		JsonObject out = Relay.msg("board");
		out.add("market", GSON.toJsonTree(board.market));
		out.add("news", GSON.toJsonTree(board.news));
		return out;
	}

	private void boardChanged() {
		saveBoard();
		relay.everyone(boardMessage());
	}

	void sendWallet(UUID who) {
		Relay.Session s = relay.session(who);
		if (s == null) {
			return;
		}
		Store.User u = store.user(who);
		newDay(u);
		JsonObject out = Relay.msg("wallet");
		out.addProperty("coins", u.coins);
		out.add("owned", GSON.toJsonTree(u.owned));
		out.addProperty("day", u.questDay);
		out.add("claimed", GSON.toJsonTree(u.claimed));
		JsonArray trades = new JsonArray();
		for (Store.Trade t : u.trades) {
			JsonObject o = GSON.toJsonTree(t).getAsJsonObject();
			o.addProperty("name", store.user(t.from()).name);
			trades.add(o);
		}
		out.add("trades", trades);
		Relay.send(s, out);
	}

	private static void newDay(Store.User u) {
		long day = Daily.today().toEpochDay();
		if (u.questDay != day) {
			u.questDay = day;
			u.claimed.clear();
		}
	}

	// ---- requests ----

	/** Returns false when the request is not about any of this. */
	boolean handle(Relay.Session s, String type, JsonObject m) {
		Store.User me = store.user(s.uuid);
		switch (type) {
			case "buy" -> buy(s, me, Relay.str(m, "id"));
			case "quest" -> quest(s, me, Relay.str(m, "id"));
			case "gift" -> gift(s, me, Relay.uuid(m), Relay.str(m, "id"));
			case "items" -> {
				UUID who = Relay.uuid(m);
				if (relay.areFriends(s, who)) {
					JsonObject out = Relay.msg("items");
					out.addProperty("uuid", who.toString());
					out.add("owned", GSON.toJsonTree(store.user(who).owned));
					Relay.send(s, out);
				}
			}
			case "trade.offer" -> offer(s, Relay.uuid(m), ids(m, "give"), ids(m, "want"));
			case "trade.answer" -> answer(s, me, Relay.str(m, "id"), m.get("yes").getAsBoolean());
			default -> {
				if (!type.startsWith("admin.")) {
					return false;
				}
				if (!shop.isOwner(s.uuid, s.name)) {
					relay.error(s, "Only the owner can do that.");
					return true;
				}
				admin(s, type.substring(6), m);
			}
		}
		return true;
	}

	private void buy(Relay.Session s, Store.User me, String id) {
		Item item = find(id);
		LocalDate day = Daily.today();
		if (item == null || owns(s.uuid, id)) {
			sendWallet(s.uuid);
			return;
		}
		int price = board.market.price(id, item.price, deal(id), System.currentTimeMillis());
		if (board.market.hidden.contains(id) || item.season != null && !item.season.on(day, board.market.seasons)) {
			relay.error(s, "That isn't for sale right now.");
		} else if (me.coins < price) {
			relay.error(s, "You need " + (price - me.coins) + " more coins.");
		} else {
			me.coins -= price;
			me.owned.add(id);
			store.save();
		}
		sendWallet(s.uuid);
	}

	private void quest(Relay.Session s, Store.User me, String id) {
		newDay(me);
		List<Daily.Quest> today = Daily.quests(Daily.today());
		Daily.Quest quest = today.stream().filter(q -> q.id().equals(id)).findFirst().orElse(null);
		if (quest != null && me.claimed.add(id)) {
			int pay = quest.reward();
			if (today.stream().allMatch(q -> me.claimed.contains(q.id()))) {
				pay += Daily.ALL_DONE;
			}
			me.coins += board.market.reward(pay, System.currentTimeMillis());
			store.save();
		}
		sendWallet(s.uuid);
	}

	private void gift(Relay.Session s, Store.User me, UUID to, String id) {
		if (!relay.areFriends(s, to)) {
			return;
		}
		if (!me.owned.contains(id)) {
			relay.error(s, "You can only give things you bought.");
		} else if (store.user(to).owned.contains(id)) {
			relay.error(s, store.user(to).name + " already has that.");
		} else {
			me.owned.remove(id);
			store.user(to).owned.add(id);
			store.save();
			relay.info(s, "Sent it to " + store.user(to).name + ".");
			relay.info(relay.session(to), s.name + " gave you a present! Look in My items.");
			sendWallet(s.uuid);
			sendWallet(to);
		}
	}

	private static Set<String> ids(JsonObject m, String key) {
		Set<String> ids = new LinkedHashSet<>();
		for (JsonElement e : m.getAsJsonArray(key)) {
			if (ids.size() < 6 && Shop.isId(e.getAsString())) {
				ids.add(e.getAsString());
			}
		}
		return ids;
	}

	private void offer(Relay.Session s, UUID to, Set<String> give, Set<String> want) {
		if (!relay.areFriends(s, to)) {
			return;
		}
		Store.User other = store.user(to);
		String problem = give.isEmpty() || want.isEmpty() ? "Pick something on both sides." : problem(s.uuid, to, give, want);
		if (problem != null) {
			relay.error(s, problem);
			return;
		}
		other.trades.removeIf(t -> t.from().equals(s.uuid));
		if (other.trades.size() >= MAX_TRADES) {
			other.trades.removeFirst();
		}
		other.trades.add(new Store.Trade(UUID.randomUUID().toString(), s.uuid, give, want));
		store.save();
		relay.info(s, "Offer sent to " + other.name + ".");
		relay.info(relay.session(to), s.name + " wants to trade with you.");
		sendWallet(to);
	}

	private String problem(UUID from, UUID to, Set<String> give, Set<String> want) {
		Store.User a = store.user(from);
		Store.User b = store.user(to);
		if (!a.owned.containsAll(give) || !b.owned.containsAll(want)) {
			return "One of you doesn't have those items anymore.";
		}
		if (give.stream().anyMatch(b.owned::contains) || want.stream().anyMatch(a.owned::contains)) {
			return "One of you already has one of those items.";
		}
		return null;
	}

	private void answer(Relay.Session s, Store.User me, String id, boolean yes) {
		Store.Trade trade = me.trades.stream().filter(t -> t.id().equals(id)).findFirst().orElse(null);
		if (trade == null) {
			relay.error(s, "That offer is gone.");
			sendWallet(s.uuid);
			return;
		}
		me.trades.remove(trade);
		Relay.Session other = relay.session(trade.from());
		if (yes) {
			String problem = problem(trade.from(), s.uuid, trade.give(), trade.want());
			if (problem != null) {
				relay.error(s, problem);
			} else {
				Store.User them = store.user(trade.from());
				them.owned.removeAll(trade.give());
				me.owned.addAll(trade.give());
				me.owned.removeAll(trade.want());
				them.owned.addAll(trade.want());
				relay.info(s, "Traded!");
				relay.info(other, s.name + " took your trade.");
			}
		} else {
			relay.info(other, s.name + " said no to your trade.");
		}
		store.save();
		sendWallet(s.uuid);
		sendWallet(trade.from());
	}

	// ---- the owner's controls ----

	private void admin(Relay.Session s, String what, JsonObject m) {
		switch (what) {
			case "players" -> {
				players(s, Relay.str(m, "search"));
				return;
			}
			case "coins" -> {
				Store.User u = store.user(Relay.uuid(m));
				u.coins = Math.clamp((long) u.coins + m.get("amount").getAsInt(), 0, MAX_COINS);
				relay.info(s, u.name + " has " + u.coins + " coins now.");
			}
			case "give" -> {
				String id = Relay.str(m, "id");
				Set<String> gifts = id.equals("everything") ? everything() : Set.of(id);
				if (!id.equals("everything") && find(id) == null) {
					relay.error(s, "That isn't in the shop.");
					return;
				}
				store.user(Relay.uuid(m)).owned.addAll(gifts);
				relay.info(s, "Given to " + store.user(Relay.uuid(m)).name + ".");
				if (!Relay.uuid(m).equals(s.uuid)) {
					relay.info(relay.session(Relay.uuid(m)), "Flow gave you a present! Look in My items.");
				}
			}
			case "take" -> {
				store.user(Relay.uuid(m)).owned.remove(Relay.str(m, "id"));
				relay.info(s, "Taken from " + store.user(Relay.uuid(m)).name + ".");
			}
			case "ban" -> {
				UUID who = Relay.uuid(m);
				boolean on = m.get("on").getAsBoolean();
				if (who.equals(s.uuid)) {
					relay.error(s, "You can't block yourself.");
					return;
				}
				store.user(who).banned = on;
				relay.info(s, store.user(who).name + (on ? " is blocked from Flow's server." : " can come back."));
				if (on && relay.session(who) != null) {
					relay.session(who).socket.close(4003, "Blocked by the owner");
				}
			}
			case "news" -> {
				String title = Relay.clip(Relay.str(m, "title").strip(), 60);
				String text = Relay.clip(Relay.str(m, "text").strip(), 600);
				if (title.isEmpty()) {
					relay.error(s, "News needs a title.");
					return;
				}
				board.news.addFirst(new News(UUID.randomUUID().toString(), title, text, System.currentTimeMillis()));
				while (board.news.size() > MAX_NEWS) {
					board.news.removeLast();
				}
				boardChanged();
				relay.info(s, "Posted.");
				return;
			}
			case "news.remove" -> {
				board.news.removeIf(n -> n.id.equals(Relay.str(m, "id")));
				boardChanged();
				return;
			}
			case "say" -> {
				JsonObject out = Relay.msg("announce");
				out.addProperty("text", Relay.clip(Relay.str(m, "text").strip(), 160));
				relay.everyone(out);
				return;
			}
			case "market" -> {
				Market market = GSON.fromJson(m.get("market"), Market.class);
				if (market.seasons == null || market.hidden == null || market.prices == null || market.prices.values().stream().anyMatch(p -> p == null || p < 0)) {
					relay.error(s, "That didn't work.");
					return;
				}
				board.market = market;
				boardChanged();
				return;
			}
			default -> {
				relay.error(s, "Unknown request.");
				return;
			}
		}
		store.save();
		if (m.has("uuid")) {
			sendWallet(Relay.uuid(m));
		}
		players(s, m.has("search") ? Relay.str(m, "search") : "");
	}

	private Set<String> everything() {
		Set<String> all = new LinkedHashSet<>(builtIn.keySet());
		all.addAll(shop.ids());
		return all;
	}

	private void players(Relay.Session s, String search) {
		JsonObject out = Relay.msg("admin");
		JsonArray list = new JsonArray();
		String wanted = search.toLowerCase(java.util.Locale.ROOT);
		int online = 0;
		for (Map.Entry<UUID, Store.User> e : store.all()) {
			boolean on = relay.session(e.getKey()) != null;
			online += on ? 1 : 0;
			if (list.size() < 60 && e.getValue().name.toLowerCase(java.util.Locale.ROOT).contains(wanted)) {
				JsonObject o = new JsonObject();
				o.addProperty("uuid", e.getKey().toString());
				o.addProperty("name", e.getValue().name);
				o.addProperty("online", on);
				o.addProperty("coins", e.getValue().coins);
				o.addProperty("items", e.getValue().owned.size());
				o.addProperty("banned", e.getValue().banned);
				list.add(o);
			}
		}
		out.add("players", list);
		out.addProperty("online", online);
		out.addProperty("total", store.all().size());
		out.addProperty("sold", store.all().stream().mapToInt(e -> e.getValue().owned.size()).sum());
		Relay.send(s, out);
	}
}
