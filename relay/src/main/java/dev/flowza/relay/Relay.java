package dev.flowza.relay;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.java_websocket.WebSocket;
import org.java_websocket.handshake.ClientHandshake;
import org.java_websocket.server.WebSocketServer;

/**
 * Connects Flow Client phones to each other, whatever Minecraft server each player is on.
 *
 * Control messages are JSON text frames. Voice, video and pose data are binary frames: the first byte is
 * the kind and the rest is opaque to the relay, which prefixes the sender's UUID and forwards it to the
 * other people in the same call. Media is never written to disk.
 *
 * Players prove who they are with Mojang's session server, the same check a Minecraft server does. The
 * player's access token never reaches this program.
 */
public final class Relay extends WebSocketServer {
	static final int PROTOCOL = 1;
	static final int MAX_CALL = 8;
	private static final int MAX_BINARY = 64 * 1024;
	private static final Gson GSON = new Gson();

	private final boolean dev;
	private final Store store;
	private final Shop shop;
	private final Economy economy;
	private final Map<UUID, Session> online = new ConcurrentHashMap<>();
	private final Map<String, Call> calls = new ConcurrentHashMap<>();
	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
	private final ExecutorService authPool = Executors.newVirtualThreadPerTaskExecutor();
	private final SecureRandom random = new SecureRandom();

	private Runnable failed = () -> System.exit(1);

	/** What to do when the server cannot start, instead of ending the program. */
	public void onFailure(Runnable action) {
		failed = action;
	}

	/** One connected phone. Fields are guarded by the relay's lock, except the media ones used on the hot path. */
	static final class Session {
		final WebSocket socket;
		String name;
		UUID claimed;
		UUID uuid;
		String serverId;
		boolean authenticating;
		volatile Call call;
		String status = "";
		String server = "";
		/** The same for everybody in one Minecraft world, and meaningless to anyone else. */
		String world = "";
		JsonArray wear = new JsonArray();
		long controlWindow;
		int controlCount;
		long mediaWindow;
		int mediaBytes;

		Session(WebSocket socket) {
			this.socket = socket;
		}
	}

	private static final class Call {
		final String id;
		final Set<UUID> members = ConcurrentHashMap.newKeySet();
		final Set<UUID> ringing = new LinkedHashSet<>();

		Call(String id) {
			this.id = id;
		}
	}

	public Relay(InetSocketAddress address, Path data, Path shop, String owner, boolean dev) {
		super(address);
		this.dev = dev;
		this.store = new Store(data);
		this.shop = new Shop(shop, owner);
		this.economy = new Economy(this, store, this.shop, data.resolveSibling(data.getFileName().toString().replaceFirst("\\.json$", "") + "-board.json"));
		setReuseAddr(true);
		setTcpNoDelay(true);
		setConnectionLostTimeout(30);
	}

	public static void main(String[] args) {
		int port = Integer.parseInt(System.getenv().getOrDefault("PORT", "8765"));
		String host = "0.0.0.0";
		Path data = Path.of("relay-data.json");
		Path shop = Path.of("shop");
		String owner = System.getenv().getOrDefault("FLOW_OWNER", "");
		boolean dev = false;
		for (int i = 0; i < args.length; i++) {
			switch (args[i]) {
				case "--port" -> port = Integer.parseInt(args[++i]);
				case "--host" -> host = args[++i];
				case "--data" -> data = Path.of(args[++i]);
				case "--shop" -> shop = Path.of(args[++i]);
				case "--owner" -> owner = args[++i];
				case "--dev" -> dev = true;
				default -> throw new IllegalArgumentException("Unknown option " + args[i]);
			}
		}
		if (dev) {
			// Without the Mojang check anyone could claim any name, so dev mode never listens on the network.
			host = "127.0.0.1";
		}
		Relay relay = new Relay(new InetSocketAddress(host, port), data, shop, owner, dev);
		Runtime.getRuntime().addShutdownHook(new Thread(relay.store::save));
		relay.start();
	}

	/** Stops the server and keeps what it knows. */
	public void close() {
		try {
			stop(500);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
		store.save();
	}

	@Override
	public void onStart() {
		System.out.println("Flow relay listening on " + getAddress() + (dev ? " (dev mode, this PC only)" : ""));
	}

	@Override
	public void onOpen(WebSocket socket, ClientHandshake handshake) {
		socket.setAttachment(new Session(socket));
	}

	@Override
	public void onError(WebSocket socket, Exception e) {
		System.err.println("Socket error: " + e);
		if (socket == null) {
			// The server itself could not start, for example because the port is taken.
			failed.run();
		}
	}

	@Override
	public void onClose(WebSocket socket, int code, String reason, boolean remote) {
		Session s = socket.getAttachment();
		if (s == null || s.uuid == null) {
			return;
		}
		synchronized (this) {
			if (online.remove(s.uuid, s)) {
				leaveCall(s);
				for (Call call : new ArrayList<>(calls.values())) {
					if (call.ringing.remove(s.uuid)) {
						settle(call);
					}
				}
				notifyFriends(s.uuid);
			}
		}
	}

	@Override
	public void onMessage(WebSocket socket, ByteBuffer data) {
		Session s = socket.getAttachment();
		Call call = s.call;
		int size = data.remaining();
		if (s.uuid == null || call == null || size < 1 || size > MAX_BINARY) {
			return;
		}
		long second = System.nanoTime() / 1_000_000_000L;
		if (s.mediaWindow != second) {
			s.mediaWindow = second;
			s.mediaBytes = 0;
		}
		s.mediaBytes += size;
		if (s.mediaBytes > 1_000_000) {
			return;
		}
		byte kind = data.get();
		ByteBuffer out = ByteBuffer.allocate(size + 16);
		out.put(kind).putLong(s.uuid.getMostSignificantBits()).putLong(s.uuid.getLeastSignificantBits()).put(data).flip();
		for (UUID member : call.members) {
			Session peer = member.equals(s.uuid) ? null : online.get(member);
			// Late video is worse than no video, so frames are dropped for a phone that can't keep up.
			if (peer != null && peer.socket.isOpen() && !(kind == 2 && peer.socket.hasBufferedData())) {
				peer.socket.send(out.duplicate());
			}
		}
	}

	@Override
	public void onMessage(WebSocket socket, String text) {
		Session s = socket.getAttachment();
		// Only the shop's owner sends anything long: a new cosmetic with its picture.
		if (text.length() > (s.uuid != null && shop.isOwner(s.uuid, s.name) ? 256 * 1024 : 8192)) {
			socket.close(1009, "too big");
			return;
		}
		try {
			JsonObject m = JsonParser.parseString(text).getAsJsonObject();
			String type = str(m, "t");
			synchronized (this) {
				long window = System.nanoTime() / 5_000_000_000L;
				if (s.controlWindow != window) {
					s.controlWindow = window;
					s.controlCount = 0;
				}
				if (++s.controlCount > 60) {
					error(s, "Slow down a little.");
					return;
				}
				if (s.uuid == null) {
					handshake(s, type, m);
				} else {
					handle(s, type, m);
				}
			}
		} catch (RuntimeException e) {
			error(s, "That request didn't make sense.");
		}
	}

	// ---- sign in ----

	private void handshake(Session s, String type, JsonObject m) {
		switch (type) {
			case "hello" -> {
				if (m.get("protocol").getAsInt() != PROTOCOL) {
					error(s, "This Flow Client version is out of date. Please update it.");
					s.socket.close(1002, "protocol");
					return;
				}
				s.name = str(m, "name");
				s.claimed = UUID.fromString(str(m, "uuid"));
				if (!s.name.matches("\\w{1,16}")) {
					s.socket.close(1002, "name");
					return;
				}
				byte[] nonce = new byte[20];
				random.nextBytes(nonce);
				s.serverId = HexFormat.of().formatHex(nonce);
				JsonObject out = msg("challenge");
				out.addProperty("serverId", s.serverId);
				out.addProperty("verify", !dev);
				send(s, out);
			}
			case "auth" -> {
				if (s.serverId == null || s.authenticating) {
					return;
				}
				s.authenticating = true;
				if (dev) {
					ready(s, s.claimed, s.name);
				} else {
					authPool.execute(() -> verify(s));
				}
			}
			default -> s.socket.close(1002, "not signed in");
		}
	}

	private void verify(Session s) {
		try {
			URI uri = URI.create("https://sessionserver.mojang.com/session/minecraft/hasJoined?username="
				+ URLEncoder.encode(s.name, StandardCharsets.UTF_8) + "&serverId=" + s.serverId);
			HttpResponse<String> r = http.send(
				HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10)).build(), HttpResponse.BodyHandlers.ofString());
			if (r.statusCode() != 200) {
				s.socket.close(4001, "Minecraft could not confirm this account");
				return;
			}
			JsonObject profile = JsonParser.parseString(r.body()).getAsJsonObject();
			UUID uuid = UUID.fromString(str(profile, "id").replaceFirst("(.{8})(.{4})(.{4})(.{4})(.{12})", "$1-$2-$3-$4-$5"));
			synchronized (this) {
				ready(s, uuid, str(profile, "name"));
			}
		} catch (Exception e) {
			s.socket.close(4001, "Could not reach Minecraft's session server");
		}
	}

	private void ready(Session s, UUID uuid, String name) {
		if (!s.socket.isOpen()) {
			return;
		}
		if (store.user(uuid).banned) {
			s.socket.close(4003, "Blocked by the owner");
			return;
		}
		s.name = name;
		s.uuid = uuid;
		store.user(uuid).name = name;
		Session old = online.put(uuid, s);
		if (old != null) {
			leaveCall(old);
			old.socket.close(4002, "Signed in somewhere else");
		}
		send(s, msg("ready"));
		sendFriends(s);
		send(s, shop.list(uuid, name));
		economy.welcome(s);
		for (Store.Message message : store.takeInbox(uuid)) {
			deliver(s, message);
		}
		notifyFriends(uuid);
		store.save();
	}

	// ---- requests from signed-in phones ----

	private void handle(Session s, String type, JsonObject m) {
		switch (type) {
			case "status" -> {
				s.status = clip(str(m, "text"), 40);
				s.server = m.has("server") ? clip(str(m, "server"), 100) : "";
				s.world = m.has("world") ? clip(str(m, "world"), 64) : "";
				notifyFriends(s.uuid);
				sendFriends(s);
			}
			case "wear" -> {
				JsonArray wear = new JsonArray();
				for (JsonElement id : m.getAsJsonArray("items")) {
					if (wear.size() < 8 && economy.owns(s.uuid, id.getAsString())) {
						wear.add(id.getAsString());
					}
				}
				s.wear = wear;
			}
			case "wear.get" -> {
				JsonObject people = new JsonObject();
				for (JsonElement id : m.getAsJsonArray("uuids")) {
					Session peer = online.get(UUID.fromString(id.getAsString()));
					if (peer != null && !peer.wear.isEmpty()) {
						people.add(peer.uuid.toString(), peer.wear);
					}
				}
				JsonObject out = msg("wear");
				out.add("people", people);
				send(s, out);
			}
			case "shop.get" -> send(s, shop.item(str(m, "id")));
			case "shop.publish", "shop.remove" -> {
				if (!shop.isOwner(s.uuid, s.name)) {
					error(s, "Only the shop's owner can do that.");
					return;
				}
				String problem = type.equals("shop.remove") ? shop.remove(str(m, "id")) : shop.publish(str(m, "id"), str(m, "data"));
				if (problem != null) {
					error(s, problem);
					return;
				}
				if (type.equals("shop.publish")) {
					economy.own(s.uuid, str(m, "id"));
				}
				for (Session everyone : online.values()) {
					send(everyone, shop.list(everyone.uuid, everyone.name));
				}
				JsonObject out = msg("info");
				out.addProperty("text", type.equals("shop.remove") ? "Taken out of the shop." : "It's in the shop now.");
				send(s, out);
			}
			case "emote" -> {
				JsonObject out = msg("emote");
				out.addProperty("uuid", s.uuid.toString());
				out.addProperty("id", clip(str(m, "id"), 20));
				nearby(s, false, out);
			}
			case "spot" -> {
				JsonObject out = msg("spot");
				out.addProperty("uuid", s.uuid.toString());
				out.addProperty("name", s.name);
				out.addProperty("dimension", clip(str(m, "dimension"), 80));
				out.addProperty("danger", m.get("danger").getAsBoolean());
				for (String axis : new String[] {"x", "y", "z"}) {
					out.addProperty(axis, m.get(axis).getAsDouble());
				}
				nearby(s, true, out);
			}
			case "friend.add" -> addFriend(s, str(m, "name"));
			case "friend.accept" -> {
				UUID other = uuid(m);
				if (store.user(s.uuid).requests.remove(other)) {
					store.user(s.uuid).friends.add(other);
					store.user(other).friends.add(s.uuid);
					friendsChanged(s.uuid, other);
				}
			}
			case "friend.remove" -> {
				UUID other = uuid(m);
				store.user(s.uuid).friends.remove(other);
				store.user(s.uuid).requests.remove(other);
				store.user(other).friends.remove(s.uuid);
				friendsChanged(s.uuid, other);
			}
			case "msg" -> {
				UUID to = uuid(m);
				String text = clip(str(m, "text"), 500).strip();
				if (text.isEmpty() || !areFriends(s, to)) {
					return;
				}
				Store.Message message = new Store.Message(s.uuid, text, System.currentTimeMillis());
				Session peer = online.get(to);
				if (peer != null) {
					deliver(peer, message);
				} else {
					store.leave(to, message);
					store.save();
				}
			}
			case "call.start" -> startCall(s, uuid(m));
			case "call.accept" -> {
				Call call = calls.get(str(m, "id"));
				if (call != null && call.ringing.remove(s.uuid)) {
					leaveCall(s);
					call.members.add(s.uuid);
					s.call = call;
					broadcastCall(call);
				}
			}
			case "call.decline" -> {
				Call call = calls.get(str(m, "id"));
				if (call != null && call.ringing.remove(s.uuid)) {
					for (UUID member : call.members) {
						JsonObject out = msg("call.declined");
						out.addProperty("name", s.name);
						send(online.get(member), out);
					}
					settle(call);
				}
			}
			case "call.end" -> leaveCall(s);
			case "ping" -> {
				JsonObject out = msg("pong");
				out.add("n", m.get("n"));
				send(s, out);
			}
			default -> {
				if (!economy.handle(s, type, m)) {
					error(s, "Unknown request.");
				}
			}
		}
	}

	/** Sends to the Flow players in the same Minecraft world. */
	private void nearby(Session from, boolean friendsOnly, JsonObject out) {
		if (from.world.isEmpty()) {
			return;
		}
		for (Session peer : online.values()) {
			if (peer != from && peer.world.equals(from.world) && (!friendsOnly || store.user(from.uuid).friends.contains(peer.uuid))) {
				send(peer, out);
			}
		}
	}

	private void addFriend(Session s, String name) {
		UUID other = store.findByName(name);
		if (other == null) {
			error(s, name + " hasn't used Flow Client yet.");
		} else if (other.equals(s.uuid)) {
			error(s, "That's you!");
		} else if (store.user(s.uuid).friends.contains(other)) {
			error(s, name + " is already your friend.");
		} else if (store.user(s.uuid).requests.remove(other)) {
			// They already asked us, so adding them back is a yes.
			store.user(s.uuid).friends.add(other);
			store.user(other).friends.add(s.uuid);
			friendsChanged(s.uuid, other);
		} else {
			store.user(other).requests.add(s.uuid);
			friendsChanged(s.uuid, other);
			JsonObject out = msg("info");
			out.addProperty("text", "Friend request sent to " + store.user(other).name + ".");
			send(s, out);
		}
	}

	private void startCall(Session s, UUID to) {
		Session peer = online.get(to);
		if (!areFriends(s, to)) {
			return;
		}
		if (peer == null) {
			error(s, store.user(to).name + " is offline.");
			return;
		}
		Call call = s.call;
		if (call == null) {
			call = new Call(UUID.randomUUID().toString());
			calls.put(call.id, call);
			call.members.add(s.uuid);
			s.call = call;
		}
		if (call.members.contains(to) || call.members.size() + call.ringing.size() >= MAX_CALL) {
			return;
		}
		if (call.ringing.add(to)) {
			JsonObject out = msg("call.incoming");
			out.addProperty("id", call.id);
			out.addProperty("uuid", s.uuid.toString());
			out.addProperty("name", s.name);
			send(peer, out);
		}
		broadcastCall(call);
	}

	private void leaveCall(Session s) {
		Call call = s.call;
		if (call == null) {
			return;
		}
		s.call = null;
		call.members.remove(s.uuid);
		send(s, msg("call.ended"));
		settle(call);
	}

	/** Ends a call that has nobody left to talk to, otherwise tells everyone who is in it now. */
	private void settle(Call call) {
		if (call.members.size() + call.ringing.size() >= 2 && !call.members.isEmpty()) {
			broadcastCall(call);
			return;
		}
		calls.remove(call.id);
		for (UUID member : call.members) {
			Session peer = online.get(member);
			if (peer != null && peer.call == call) {
				peer.call = null;
				send(peer, msg("call.ended"));
			}
		}
		for (UUID ringing : call.ringing) {
			JsonObject out = msg("call.cancelled");
			out.addProperty("id", call.id);
			send(online.get(ringing), out);
		}
	}

	private void broadcastCall(Call call) {
		JsonObject out = msg("call.state");
		out.addProperty("id", call.id);
		out.add("members", people(call.members));
		out.add("ringing", people(call.ringing));
		for (UUID member : call.members) {
			send(online.get(member), out);
		}
	}

	// ---- helpers ----

	boolean areFriends(Session s, UUID other) {
		if (store.user(s.uuid).friends.contains(other)) {
			return true;
		}
		error(s, "You can only do that with friends.");
		return false;
	}

	private void friendsChanged(UUID a, UUID b) {
		store.save();
		sendFriends(online.get(a));
		sendFriends(online.get(b));
	}

	private void notifyFriends(UUID uuid) {
		for (UUID friend : store.user(uuid).friends) {
			sendFriends(online.get(friend));
		}
	}

	private void sendFriends(Session s) {
		if (s == null) {
			return;
		}
		JsonObject out = msg("friends");
		JsonArray friends = people(store.user(s.uuid).friends);
		friends.forEach(e -> {
			Session peer = online.get(UUID.fromString(str(e.getAsJsonObject(), "uuid")));
			e.getAsJsonObject().addProperty("online", peer != null);
			e.getAsJsonObject().addProperty("status", peer == null ? "" : peer.status);
			e.getAsJsonObject().addProperty("server", peer == null ? "" : peer.server);
			e.getAsJsonObject().addProperty("here", peer != null && !peer.world.isEmpty() && peer.world.equals(s.world));
		});
		out.add("friends", friends);
		out.add("requests", people(store.user(s.uuid).requests));
		send(s, out);
	}

	Session session(UUID uuid) {
		return online.get(uuid);
	}

	void everyone(JsonObject out) {
		online.values().forEach(s -> send(s, out));
	}

	void info(Session s, String text) {
		JsonObject out = msg("info");
		out.addProperty("text", text);
		send(s, out);
	}

	private JsonArray people(Iterable<UUID> uuids) {
		JsonArray array = new JsonArray();
		for (UUID uuid : uuids) {
			JsonObject o = new JsonObject();
			o.addProperty("uuid", uuid.toString());
			o.addProperty("name", store.user(uuid).name);
			array.add(o);
		}
		return array;
	}

	private void deliver(Session s, Store.Message message) {
		JsonObject out = msg("msg");
		out.addProperty("uuid", message.from().toString());
		out.addProperty("text", message.text());
		out.addProperty("time", message.time());
		send(s, out);
	}

	void error(Session s, String text) {
		JsonObject out = msg("error");
		out.addProperty("text", text);
		send(s, out);
	}

	static void send(Session s, JsonObject m) {
		if (s != null && s.socket.isOpen()) {
			s.socket.send(GSON.toJson(m));
		}
	}

	static JsonObject msg(String type) {
		JsonObject o = new JsonObject();
		o.addProperty("t", type);
		return o;
	}

	static UUID uuid(JsonObject m) {
		return UUID.fromString(str(m, "uuid"));
	}

	static String str(JsonObject m, String key) {
		return m.get(key).getAsString();
	}

	static String clip(String s, int max) {
		return s.length() > max ? s.substring(0, max) : s;
	}
}
