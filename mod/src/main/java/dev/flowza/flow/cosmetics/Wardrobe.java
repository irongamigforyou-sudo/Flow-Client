package dev.flowza.flow.cosmetics;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.flowza.flow.FlowClient;
import dev.flowza.flow.social.Board;
import dev.flowza.flow.social.Emotes;
import dev.flowza.flow.social.Quests;
import dev.flowza.shared.Daily;
import dev.flowza.shared.Purse;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerSkin;

/** Your coins, what you own and wear, and what the Flow players around you wear. */
public final class Wardrobe {
	static final RenderStateDataKey<List<Cosmetic>> WORN = RenderStateDataKey.create(() -> "Flow cosmetics");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = Catalog.HOME.resolve("wardrobe.json");

	private static Purse purse = new Purse();
	private static long readAt;
	private static final Map<UUID, List<String>> OTHERS = new HashMap<>();
	private static List<Cosmetic> mine;
	private static int ticks;

	private Wardrobe() {
	}

	public static void load() {
		mine = null;
		if (!Files.exists(FILE)) {
			return;
		}
		try {
			readAt = Files.getLastModifiedTime(FILE).toMillis();
			Purse read = GSON.fromJson(Files.readString(FILE), Purse.class);
			if (read != null && read.whole()) {
				purse = read;
			}
		} catch (IOException | RuntimeException e) {
			FlowClient.LOG.warn("Could not read {}", FILE, e);
			try {
				// Keep the unreadable file, so what somebody owned can still be recovered by hand.
				Files.move(FILE, FILE.resolveSibling("wardrobe-broken-" + System.currentTimeMillis() + ".json"));
			} catch (IOException ignored) {
				FlowClient.LOG.warn("Could not set {} aside", FILE);
			}
		}
	}

	public static void save() {
		mine = null;
		try {
			Files.createDirectories(FILE.getParent());
			Path tmp = FILE.resolveSibling("wardrobe.json.tmp");
			Files.writeString(tmp, GSON.toJson(purse));
			Files.move(tmp, FILE, StandardCopyOption.REPLACE_EXISTING);
			readAt = Files.getLastModifiedTime(FILE).toMillis();
		} catch (IOException e) {
			FlowClient.LOG.warn("Could not save {}", FILE, e);
		}
	}

	/** The launcher changes the same file, for example when something is bought there. */
	private static void checkFile() {
		try {
			if (Files.exists(FILE) && Files.getLastModifiedTime(FILE).toMillis() != readAt) {
				load();
				if (FlowClient.phone().online()) {
					sendPending();
					FlowClient.phone().sendWorn();
				}
			}
		} catch (IOException e) {
			FlowClient.LOG.debug("Could not look at {}", FILE, e);
		}
	}

	public static Purse purse() {
		return purse;
	}

	// ---- shopping ----

	public static int coins() {
		return purse.coins;
	}

	public static boolean owns(Cosmetic c) {
		return c.data.price == 0 || purse.owned.contains(c.id) || Catalog.isOwn(c.id);
	}

	/** Something that was bought or won, so it can be given away. */
	public static List<Cosmetic> tradeable() {
		return purse.owned.stream().map(Catalog::get).filter(c -> c != null && !Catalog.isOwn(c.id)).toList();
	}

	/** Everything that can be given to somebody. */
	public static List<Cosmetic> giftable() {
		return Catalog.shop().stream().filter(c -> c.data.price > 0).toList();
	}

	/** Three picks that change every day and are the same for everybody. */
	static List<Cosmetic> today() {
		return Daily.deals(Catalog.always(), Daily.today()).stream().map(Catalog::get).filter(Objects::nonNull).toList();
	}

	public static int price(Cosmetic c) {
		return Board.market().price(c.id, c.data.price, today().contains(c), System.currentTimeMillis());
	}

	/** Whether it can be bought at the moment. Things that belong to a season come and go. */
	public static boolean sold(Cosmetic c) {
		return !Board.market().hidden.contains(c.id) && (c.season == null || c.season.on(Daily.today(), Board.market().seasons));
	}

	static boolean buy(Cosmetic c) {
		int price = price(c);
		if (owns(c) || !sold(c) || purse.coins < price) {
			return false;
		}
		purse.coins -= price;
		purse.owned.add(c.id);
		if (FlowClient.phone().online()) {
			FlowClient.phone().send("buy", "id", c.id);
		} else {
			purse.pending.add(c.id);
		}
		save();
		return true;
	}

	/** Tells the server what was bought while it was out of reach. */
	public static void sendPending() {
		if (!purse.pending.isEmpty()) {
			purse.pending.forEach(id -> FlowClient.phone().send("buy", "id", id));
			purse.pending.clear();
			save();
		}
	}

	/** The server's word on what you have. */
	public static void receiveWallet(JsonObject m) {
		purse.coins = m.get("coins").getAsInt();
		List<String> before = List.copyOf(purse.owned);
		purse.owned.clear();
		m.getAsJsonArray("owned").forEach(id -> purse.owned.add(id.getAsString()));
		Quests.receive(m);
		save();
		if (!before.equals(List.copyOf(purse.owned))) {
			FlowClient.phone().sendWorn();
		}
	}

	public static boolean wears(Cosmetic c) {
		return c.id.equals(purse.worn.get(c.type.name()));
	}

	static void wear(Cosmetic c, boolean on) {
		if (on) {
			purse.worn.put(c.type.name(), c.id);
		} else {
			purse.worn.remove(c.type.name(), c.id);
		}
		save();
		FlowClient.phone().sendWorn();
	}

	public static List<Cosmetic> mine() {
		if (mine == null) {
			mine = purse.worn.values().stream().map(Catalog::get).filter(c -> c != null && owns(c)).toList();
		}
		// The shop may have been changed since the list was made.
		if (mine.stream().anyMatch(c -> Catalog.get(c.id) != c)) {
			mine = null;
			return mine();
		}
		return mine;
	}

	// ---- showing it ----

	static List<Cosmetic> of(UUID uuid) {
		if (uuid.equals(Minecraft.getInstance().getUser().getProfileId())) {
			return mine();
		}
		List<String> worn = OTHERS.get(uuid);
		return worn == null ? List.of() : worn.stream().map(Catalog::get).filter(Objects::nonNull).toList();
	}

	public static void dress(AvatarRenderState state, AbstractClientPlayer player) {
		dress(state, of(player.getUUID()));
		state.setData(Emotes.NOW, Emotes.now(player));
	}

	static void dress(AvatarRenderState state, List<Cosmetic> worn) {
		state.setData(WORN, worn);
		for (Cosmetic c : worn) {
			Identifier cape = c.type == Cosmetic.Type.CAPE ? c.texture(state.ageInTicks) : null;
			if (cape != null) {
				ClientAsset.Texture texture = new ClientAsset.ResourceTexture(cape, cape);
				state.skin = new PlayerSkin(state.skin.body(), texture, texture, state.skin.model(), state.skin.secure());
				state.showCape = true;
			}
		}
		if (worn.stream().anyMatch(c -> c.type == Cosmetic.Type.WINGS || c.type == Cosmetic.Type.BACK)) {
			// Whatever lies on a cape keeps it from swinging, or it would swing right through.
			state.capeLean = 0;
			state.capeLean2 = 0;
			state.capeFlap = 0;
		}
	}

	public static void tick(Minecraft mc) {
		ticks++;
		if (ticks % 20 == 0) {
			checkFile();
		}
		Pets.tick(mc);
		if (mc.level == null || mc.player == null) {
			OTHERS.clear();
			return;
		}
		if (ticks % 100 == 1) {
			FlowClient.phone().askWorn(mc.level.players().stream().map(AbstractClientPlayer::getUUID)
				.filter(u -> !u.equals(mc.player.getUUID())).limit(100).toList());
		}
		for (AbstractClientPlayer p : mc.level.players()) {
			boolean seen = p != mc.player || !mc.options.getCameraType().isFirstPerson();
			if (seen && !p.isInvisible() && !p.isSpectator() && p.distanceToSqr(mc.player) < 48 * 48) {
				for (Cosmetic c : of(p.getUUID())) {
					if (c.type == Cosmetic.Type.AURA) {
						Aura.tick(mc.level, p, c, ticks);
					}
				}
			}
		}
	}

	// ---- telling other Flow players ----

	public static JsonArray wornIds() {
		JsonArray ids = new JsonArray();
		// Your own creations stay on this PC until they are in the shop, so nobody else could draw them.
		mine().stream().map(c -> Catalog.isOwn(c.id) ? Catalog.shopId(c) : c.id).filter(id -> !Catalog.isOwn(id) && Catalog.get(id) != null).forEach(ids::add);
		return ids;
	}

	public static void receive(JsonObject people) {
		OTHERS.clear();
		for (Map.Entry<String, JsonElement> e : people.entrySet()) {
			List<String> ids = new ArrayList<>();
			for (JsonElement id : e.getValue().getAsJsonArray()) {
				if (ids.size() < Cosmetic.Type.values().length) {
					ids.add(id.getAsString());
				}
			}
			OTHERS.put(UUID.fromString(e.getKey()), ids);
		}
	}
}
