package dev.flowza.flow.phone;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.exceptions.AuthenticationException;
import dev.flowza.flow.FlowClient;
import dev.flowza.flow.cosmetics.Catalog;
import dev.flowza.flow.cosmetics.Wardrobe;
import dev.flowza.flow.mixin.BiomeManagerAccessor;
import dev.flowza.flow.social.Board;
import dev.flowza.flow.social.Emotes;
import dev.flowza.flow.social.Quests;
import dev.flowza.flow.social.Spots;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;

/**
 * The phone's line to the call server. State is only touched on the game thread; the network side runs on
 * one worker thread so nothing here can stall a frame.
 */
public final class PhoneClient {
	private static final int PROTOCOL = 1;
	static final byte VOICE = 1;
	static final byte VIDEO = 2;
	static final byte POSE = 3;

	/** Server is the address they share, or nothing. Here means they are in the same world as you. */
	public record Friend(UUID uuid, String name, boolean online, String status, String server, boolean here) {
	}

	/** Somebody offers some of their cosmetics for some of yours. */
	public record Trade(String id, String name, List<String> give, List<String> want) {
	}

	public record Text(boolean mine, String text, long time) {
	}

	public record Incoming(String id, UUID uuid, String name) {
	}

	private final Minecraft mc;
	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
	private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor(r -> {
		Thread t = new Thread(r, "Flow phone");
		t.setDaemon(true);
		return t;
	});
	private final Voice voice = new Voice(this);
	private final AtomicInteger queuedVideo = new AtomicInteger();

	private volatile WebSocket socket;
	private volatile boolean closed;
	private volatile boolean signedIn;
	private int retrySeconds = 5;

	private String state = "Offline";
	private String notice = "";
	private long noticeUntil;
	final List<Friend> friends = new ArrayList<>();
	final List<Friend> requests = new ArrayList<>();
	final Map<UUID, List<Text>> chats = new HashMap<>();
	final Map<UUID, Integer> unread = new HashMap<>();
	final List<Trade> trades = new ArrayList<>();
	private JsonObject players;
	private final Map<UUID, List<String>> theirItems = new HashMap<>();
	private String announcement = "";
	private long announcedAt;
	private Incoming incoming;
	private String callId;
	private final Map<UUID, PeerView> peers = new LinkedHashMap<>();
	private List<String> ringing = List.of();
	private long callStarted;
	private boolean muted;
	private boolean sharing;
	private int ticks;
	private String sentStatus = "";

	public PhoneClient(Minecraft mc) {
		this.mc = mc;
	}

	// ---- connection ----

	public void connect() {
		String address = FlowClient.CONFIG.relay.strip();
		if (address.isEmpty()) {
			state = "No call server set up yet";
			return;
		}
		state = "Connecting...";
		worker.execute(() -> open(address));
	}

	/** Drops the current line and dials the address in the settings. */
	public void reconnect() {
		WebSocket old = socket;
		socket = null;
		signedIn = false;
		if (old != null) {
			old.abort();
		}
		reset();
		connect();
	}

	private void open(String address) {
		try {
			URI uri = URI.create(address);
			// Voice and private texts should not cross the internet unencrypted.
			if (!"wss".equals(uri.getScheme()) && !isThisPc(uri.getHost())) {
				onGame(() -> state = "The call server address must start with wss://");
				return;
			}
			socket = http.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(8)).buildAsync(uri, new Listener()).join();
			JsonObject hello = msg("hello");
			hello.addProperty("protocol", PROTOCOL);
			hello.addProperty("name", mc.getUser().getName());
			hello.addProperty("uuid", mc.getUser().getProfileId().toString());
			sendNow(hello);
		} catch (RuntimeException e) {
			FlowClient.LOG.info("Could not reach the call server: {}", e.toString());
			lost(null);
		}
	}

	private static boolean isThisPc(String host) {
		return "localhost".equals(host) || "127.0.0.1".equals(host);
	}

	private void lost(WebSocket which) {
		if (closed || which != null && which != socket) {
			return;
		}
		socket = null;
		signedIn = false;
		int wait = retrySeconds;
		retrySeconds = Math.min(120, retrySeconds * 2);
		onGame(() -> {
			reset();
			state = "Offline, trying again soon";
		});
		worker.schedule(() -> {
			if (socket == null && !closed) {
				open(FlowClient.CONFIG.relay.strip());
			}
		}, wait, TimeUnit.SECONDS);
	}

	public void close() {
		closed = true;
		voice.stop();
		WebSocket s = socket;
		if (s != null) {
			s.abort();
		}
		worker.shutdownNow();
	}

	private void reset() {
		friends.clear();
		requests.clear();
		incoming = null;
		endCall();
		sentStatus = "";
	}

	private final class Listener implements WebSocket.Listener {
		private final StringBuilder text = new StringBuilder();
		private final ByteArrayOutputStream binary = new ByteArrayOutputStream();

		@Override
		public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
			text.append(data);
			if (last) {
				String full = text.toString();
				text.setLength(0);
				try {
					JsonObject m = JsonParser.parseString(full).getAsJsonObject();
					if ("challenge".equals(m.get("t").getAsString())) {
						worker.execute(() -> prove(m));
					} else {
						onGame(() -> handle(m));
					}
				} catch (RuntimeException e) {
					FlowClient.LOG.warn("Unreadable message from the call server", e);
				}
			}
			ws.request(1);
			return null;
		}

		@Override
		public CompletionStage<?> onBinary(WebSocket ws, ByteBuffer data, boolean last) {
			byte[] part = new byte[data.remaining()];
			data.get(part);
			binary.writeBytes(part);
			if (last) {
				byte[] full = binary.toByteArray();
				binary.reset();
				if (full.length > 17) {
					media(ByteBuffer.wrap(full));
				}
			}
			ws.request(1);
			return null;
		}

		@Override
		public CompletionStage<?> onClose(WebSocket ws, int code, String reason) {
			FlowClient.LOG.info("Call server closed the line: {} {}", code, reason);
			lost(ws);
			return null;
		}

		@Override
		public void onError(WebSocket ws, Throwable error) {
			FlowClient.LOG.info("Lost the call server: {}", error.toString());
			lost(ws);
		}
	}

	/** Shows Mojang's session server that we own this account, exactly like joining a Minecraft server does. */
	private void prove(JsonObject challenge) {
		try {
			String serverId = challenge.get("serverId").getAsString();
			if (!serverId.matches("[0-9a-f]{40}")) {
				throw new IllegalStateException("odd challenge");
			}
			if (challenge.get("verify").getAsBoolean()) {
				mc.services().sessionService().joinServer(mc.getUser().getProfileId(), mc.getUser().getAccessToken(), serverId);
			}
			sendNow(msg("auth"));
		} catch (AuthenticationException | RuntimeException e) {
			FlowClient.LOG.warn("Could not confirm the Minecraft account: {}", e.toString());
			onGame(() -> state = "Minecraft couldn't confirm your account");
		}
	}

	private void onGame(Runnable action) {
		mc.execute(action);
	}

	private void sendNow(JsonObject m) {
		WebSocket s = socket;
		if (s != null) {
			s.sendText(m.toString(), true).join();
		}
	}

	private void send(JsonObject m) {
		if (!closed) {
			worker.execute(() -> {
				try {
					sendNow(m);
				} catch (RuntimeException e) {
					FlowClient.LOG.debug("Send failed", e);
				}
			});
		}
	}

	void sendMedia(byte kind, byte[] data, int length) {
		if (closed || !signedIn) {
			return;
		}
		// If the upload falls behind, skip pictures so voice stays live.
		if (kind == VIDEO && queuedVideo.get() >= 2) {
			return;
		}
		ByteBuffer out = ByteBuffer.allocate(length + 1).put(kind).put(data, 0, length).flip();
		if (kind == VIDEO) {
			queuedVideo.incrementAndGet();
		}
		worker.execute(() -> {
			try {
				WebSocket s = socket;
				if (s != null) {
					s.sendBinary(out, true).join();
				}
			} catch (RuntimeException e) {
				FlowClient.LOG.debug("Send failed", e);
			} finally {
				if (kind == VIDEO) {
					queuedVideo.decrementAndGet();
				}
			}
		});
	}

	// ---- messages from the server ----

	private void media(ByteBuffer data) {
		byte kind = data.get();
		UUID from = new UUID(data.getLong(), data.getLong());
		byte[] body = new byte[data.remaining()];
		data.get(body);
		switch (kind) {
			case VOICE -> voice.receive(from, body);
			case VIDEO -> Camera.decode(body, image -> onGame(() -> {
				PeerView peer = peers.get(from);
				if (peer == null) {
					image.close();
				} else {
					peer.picture(image);
				}
			}));
			case POSE -> onGame(() -> {
				PeerView peer = peers.get(from);
				if (peer != null && body.length >= 10) {
					peer.pose(ByteBuffer.wrap(body));
				}
			});
			default -> { }
		}
	}

	private void handle(JsonObject m) {
		switch (m.get("t").getAsString()) {
			case "ready" -> {
				signedIn = true;
				retrySeconds = 5;
				state = "Online";
				Wardrobe.sendPending();
				sendStatus();
				sendWorn();
			}
			case "wallet" -> {
				trades.clear();
				for (JsonElement e : m.getAsJsonArray("trades")) {
					JsonObject o = e.getAsJsonObject();
					trades.add(new Trade(o.get("id").getAsString(), o.get("name").getAsString(), strings(o.getAsJsonArray("give")), strings(o.getAsJsonArray("want"))));
				}
				theirItems.clear();
				Wardrobe.receiveWallet(m);
			}
			case "items" -> theirItems.put(UUID.fromString(m.get("uuid").getAsString()), strings(m.getAsJsonArray("owned")));
			case "board" -> Board.receive(m);
			case "announce" -> {
				announcement = m.get("text").getAsString();
				announcedAt = System.currentTimeMillis();
				sound(1);
			}
			case "emote" -> Emotes.receive(UUID.fromString(m.get("uuid").getAsString()), m.get("id").getAsString());
			case "spot" -> Spots.receive(m);
			case "admin" -> players = m;
			case "wear" -> Wardrobe.receive(m.getAsJsonObject("people"));
			case "shop" -> {
				JsonObject next = Catalog.receive(m);
				if (next != null) {
					send(next);
				}
			}
			case "friends" -> {
				read(m.getAsJsonArray("friends"), friends);
				friends.sort((a, b) -> a.online != b.online ? a.online ? -1 : 1 : a.name.compareToIgnoreCase(b.name));
				int before = requests.size();
				read(m.getAsJsonArray("requests"), requests);
				if (requests.size() > before) {
					tell(requests.getLast().name + " wants to be friends");
				}
			}
			case "msg" -> {
				UUID from = UUID.fromString(m.get("uuid").getAsString());
				chats.computeIfAbsent(from, u -> new ArrayList<>()).add(new Text(false, m.get("text").getAsString(), m.get("time").getAsLong()));
				unread.merge(from, 1, Integer::sum);
				if (!FlowClient.CONFIG.doNotDisturb) {
					tell(name(from) + ": " + m.get("text").getAsString());
					sound(1.6f);
				}
			}
			case "call.incoming" -> {
				if (!FlowClient.CONFIG.doNotDisturb) {
					incoming = new Incoming(m.get("id").getAsString(), UUID.fromString(m.get("uuid").getAsString()), m.get("name").getAsString());
				}
			}
			case "call.cancelled" -> {
				if (incoming != null && incoming.id.equals(m.get("id").getAsString())) {
					tell("Missed call from " + incoming.name);
					incoming = null;
				}
			}
			case "call.declined" -> tell(m.get("name").getAsString() + " can't talk right now");
			case "call.state" -> callState(m);
			case "call.ended" -> {
				if (callId != null) {
					tell("Call ended");
				}
				endCall();
			}
			case "info", "error" -> tell(m.get("text").getAsString());
			default -> { }
		}
	}

	private void callState(JsonObject m) {
		callId = m.get("id").getAsString();
		List<Friend> members = new ArrayList<>();
		read(m.getAsJsonArray("members"), members);
		List<Friend> waiting = new ArrayList<>();
		read(m.getAsJsonArray("ringing"), waiting);
		ringing = waiting.stream().map(Friend::name).toList();
		UUID me = mc.getUser().getProfileId();
		members.removeIf(f -> f.uuid.equals(me));
		peers.entrySet().removeIf(e -> {
			boolean gone = members.stream().noneMatch(f -> f.uuid.equals(e.getKey()));
			if (gone) {
				e.getValue().close();
				voice.forget(e.getKey());
			}
			return gone;
		});
		for (Friend f : members) {
			peers.computeIfAbsent(f.uuid, u -> new PeerView(u, f.name));
		}
		if (!peers.isEmpty() && callStarted == 0) {
			callStarted = System.currentTimeMillis();
			voice.start();
		}
	}

	private void endCall() {
		callId = null;
		callStarted = 0;
		sharing = false;
		muted = false;
		ringing = List.of();
		peers.values().forEach(PeerView::close);
		peers.clear();
		voice.stop();
	}

	private static List<String> strings(JsonArray from) {
		List<String> all = new ArrayList<>();
		from.forEach(e -> all.add(e.getAsString()));
		return all;
	}

	private static void read(JsonArray from, List<Friend> to) {
		to.clear();
		for (JsonElement e : from) {
			JsonObject o = e.getAsJsonObject();
			to.add(new Friend(UUID.fromString(o.get("uuid").getAsString()), o.get("name").getAsString(),
				o.has("online") && o.get("online").getAsBoolean(), o.has("status") ? o.get("status").getAsString() : "",
				o.has("server") ? o.get("server").getAsString() : "", o.has("here") && o.get("here").getAsBoolean()));
		}
	}

	// ---- things the player does ----

	/** Sends a request made of names and values. */
	public void send(String type, Object... parts) {
		if (!signedIn) {
			return;
		}
		JsonObject m = msg(type);
		for (int i = 0; i < parts.length; i += 2) {
			String key = (String) parts[i];
			switch (parts[i + 1]) {
				case JsonElement e -> m.add(key, e);
				case Number n -> m.addProperty(key, n);
				case Boolean b -> m.addProperty(key, b);
				default -> m.addProperty(key, parts[i + 1].toString());
			}
		}
		send(m);
	}

	public void addFriend(String name) {
		if (name.matches("\\w{1,16}")) {
			JsonObject m = msg("friend.add");
			m.addProperty("name", name);
			send(m);
		} else {
			tell("Type their Minecraft name");
		}
	}

	public void toPerson(String type, UUID uuid) {
		JsonObject m = msg(type);
		m.addProperty("uuid", uuid.toString());
		send(m);
	}

	void text(UUID to, String text) {
		if (!text.isBlank()) {
			JsonObject m = msg("msg");
			m.addProperty("uuid", to.toString());
			m.addProperty("text", text);
			send(m);
			Quests.count("text", 1);
			chats.computeIfAbsent(to, u -> new ArrayList<>()).add(new Text(true, text, System.currentTimeMillis()));
		}
	}

	public void accept() {
		answer("call.accept");
	}

	void decline() {
		answer("call.decline");
	}

	private void answer(String type) {
		if (incoming != null) {
			JsonObject m = msg(type);
			m.addProperty("id", incoming.id);
			send(m);
			incoming = null;
		}
	}

	void hangUp() {
		send(msg("call.end"));
		endCall();
	}

	public void toggleMute() {
		if (inCall()) {
			muted = !muted;
		}
	}

	/** Switches between showing your skin and showing what you see. */
	public void flipCamera() {
		if (inCall()) {
			sharing = !sharing;
			sendPose();
		}
	}

	public void sendStatus() {
		String status = "In the menus";
		String server = "";
		String world = "";
		if (mc.level != null) {
			boolean share = FlowClient.CONFIG.shareServer && mc.getCurrentServer() != null && !mc.getCurrentServer().isLan();
			server = share ? mc.getCurrentServer().ip : "";
			status = mc.getCurrentServer() == null ? "In singleplayer" : share ? "On " + server : "On a server";
			world = world();
		}
		if (signedIn && !(status + world).equals(sentStatus)) {
			sentStatus = status + world;
			send("status", "text", status, "server", server, "world", world);
		}
	}

	/** Everyone in the same Minecraft world gets the same code here, and it says nothing about which world that is. */
	private String world() {
		try {
			long seed = ((BiomeManagerAccessor) mc.level.getBiomeManager()).flow$seed();
			byte[] hash = MessageDigest.getInstance("SHA-256").digest(("flow world " + seed).getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(hash, 0, 16);
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	/** Tells other Flow players which cosmetics to draw on you. */
	public void sendWorn() {
		if (signedIn) {
			JsonObject m = msg("wear");
			m.add("items", Wardrobe.wornIds());
			send(m);
		}
	}

	/** Asks what the players around you wear. The server only answers for people using Flow. */
	public void askWorn(List<UUID> players) {
		if (signedIn && !players.isEmpty()) {
			JsonObject m = msg("wear.get");
			JsonArray uuids = new JsonArray();
			players.forEach(u -> uuids.add(u.toString()));
			m.add("uuids", uuids);
			send(m);
		}
	}

	/** Puts a cosmetic in everybody's shop, or takes it out when there is no data. Only the owner may. */
	public void publish(String id, String data) {
		JsonObject m = msg(data == null ? "shop.remove" : "shop.publish");
		m.addProperty("id", id);
		if (data != null) {
			m.addProperty("data", data);
		}
		send(m);
	}

	// ---- every tick ----

	public void tick() {
		ticks++;
		if (incoming != null && ticks % 16 == 0) {
			sound(ticks % 32 == 0 ? 1.2f : 1.5f);
		}
		if (callId != null && peers.isEmpty() && ticks % 40 == 0) {
			sound(0.7f);
		}
		if (!peers.isEmpty() && ticks % 2 == 0) {
			sendPose();
		}
		if (ticks % 40 == 0) {
			sendStatus();
		}
	}

	private void sendPose() {
		LocalPlayer p = mc.player;
		ByteBuffer pose = ByteBuffer.allocate(10);
		pose.put((byte) (sharing && mc.level != null ? 1 : 0));
		pose.putFloat(p == null ? 0 : p.getYHeadRot() - p.yBodyRot);
		pose.putFloat(p == null ? 0 : p.getXRot());
		pose.put((byte) (muted ? 1 : 0));
		sendMedia(POSE, pose.array(), 10);
	}

	private void sound(float pitch) {
		mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BELL.value(), pitch, 0.5f));
	}

	public void say(String text) {
		tell(text);
	}

	private void tell(String text) {
		notice = text;
		noticeUntil = System.currentTimeMillis() + 5000;
	}

	// ---- what the screens read ----

	public String state() {
		return state;
	}

	public boolean online() {
		return signedIn;
	}

	public List<Friend> friends() {
		return friends;
	}

	public List<Friend> requests() {
		return requests;
	}

	public List<Trade> trades() {
		return trades;
	}

	/** What a friend could trade. Asks the server the first time and is null until it answers. */
	public List<String> itemsOf(UUID friend) {
		if (!theirItems.containsKey(friend)) {
			theirItems.put(friend, null);
			send("items", "uuid", friend);
		}
		return theirItems.get(friend);
	}

	/** The last answer to the owner looking somebody up, or null. */
	public JsonObject players() {
		return players;
	}

	/** A message from the owner to everybody, for as long as it should be shown. */
	public String announcement() {
		return System.currentTimeMillis() - announcedAt < 9000 ? announcement : "";
	}

	public String notice() {
		return System.currentTimeMillis() < noticeUntil ? notice : "";
	}

	public Incoming incoming() {
		return incoming;
	}

	public boolean inCall() {
		return callId != null;
	}

	public boolean muted() {
		return muted;
	}

	public boolean sharing() {
		return sharing;
	}

	/** True only while there is somebody to receive the picture. */
	boolean wantsPicture() {
		return sharing && signedIn && !peers.isEmpty();
	}

	public PeerView firstPeer() {
		return peers.isEmpty() ? null : peers.values().iterator().next();
	}

	List<PeerView> peers() {
		return new ArrayList<>(peers.values());
	}

	List<String> ringing() {
		return ringing;
	}

	Voice voice() {
		return voice;
	}

	int unreadTotal() {
		return unread.values().stream().mapToInt(Integer::intValue).sum();
	}

	String callTime() {
		long s = callStarted == 0 ? 0 : (System.currentTimeMillis() - callStarted) / 1000;
		return String.format("%d:%02d", s / 60, s % 60);
	}

	String name(UUID uuid) {
		return friends.stream().filter(f -> f.uuid.equals(uuid)).map(Friend::name).findFirst().orElse("Friend");
	}

	private static JsonObject msg(String type) {
		JsonObject m = new JsonObject();
		m.addProperty("t", type);
		return m;
	}
}