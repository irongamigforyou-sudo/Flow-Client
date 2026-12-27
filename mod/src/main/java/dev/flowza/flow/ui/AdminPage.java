package dev.flowza.flow.ui;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.flowza.flow.FlowClient;
import dev.flowza.flow.cosmetics.Catalog;
import dev.flowza.flow.cosmetics.Cosmetic;
import dev.flowza.flow.cosmetics.Wardrobe;
import dev.flowza.flow.phone.PeerView;
import dev.flowza.flow.phone.PhoneClient;
import dev.flowza.flow.social.Board;
import dev.flowza.shared.Daily;
import dev.flowza.shared.Market;
import dev.flowza.shared.Season;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** The owner's controls. The server checks every one of these again, so seeing this page would not be enough to use it. */
final class AdminPage extends Page {
	private static final Gson GSON = new Gson();
	private static final String[] TABS = {"Me", "Players", "News", "Shop"};
	private static final long DAY = 86_400_000L;

	private int tab;
	private UUID chosen;
	private Cosmetic.Type type;
	private Cosmetic pricing;
	private boolean blocking;
	private long asked;
	private final Field search = new Field(16, text -> look());
	private final Field amount = new Field(8, text -> { });
	private final Field title = new Field(60, text -> { });
	private final Field story = new Field(600, text -> post());
	private final Field shout = new Field(160, text -> shout());

	AdminPage() {
		super("Admin", Icon.CROWN);
	}

	@Override
	public boolean shown() {
		return FlowClient.phone() != null && FlowClient.phone().online() && Catalog.canPublish();
	}

	private static PhoneClient phone() {
		return FlowClient.phone();
	}

	private void look() {
		asked = System.currentTimeMillis();
		phone().send("admin.players", "search", search.text());
	}

	@Override
	public int draw(FlowScreen s, GuiGraphicsExtractor g, int x, int y, int w) {
		if (System.currentTimeMillis() - asked > 10_000) {
			look();
		}
		y = s.choice(g, x, y, w, "", TABS, tab, i -> {
			tab = i;
			chosen = null;
			pricing = null;
			s.toTop();
		});
		return switch (tab) {
			case 0 -> person(s, g, x, y, w, Minecraft.getInstance().getUser().getProfileId(), "yourself", Wardrobe.coins());
			case 1 -> players(s, g, x, y, w);
			case 2 -> news(s, g, x, y, w);
			default -> shop(s, g, x, y, w);
		};
	}

	// ---- people ----

	private int players(FlowScreen s, GuiGraphicsExtractor g, int x, int y, int w) {
		Theme t = s.t;
		JsonObject answer = phone().players();
		if (answer == null) {
			return s.note(g, x, y, w, "Looking...");
		}
		if (chosen == null) {
			String[] labels = {"online", "players", "items owned"};
			String[] keys = {"online", "total", "sold"};
			int each = (w - 16) / 3;
			for (int i = 0; i < 3; i++) {
				int at = x + i * (each + 8);
				Draw.round(g, at, y, each, 34, 7, t.raised());
				Draw.bigCenter(g, answer.get(keys[i]).getAsString(), at + each / 2, y + 5, 1.4f, t.text());
				Draw.center(g, labels[i], at + each / 2, y + 22, t.muted());
			}
			y += 43;
			s.field(g, search, x, y, w - 66, 20, "Find a player");
			s.button(g, x + w - 60, y, 60, 20, "Search", FlowScreen.Kind.QUIET, this::look);
			y += 29;
		}
		for (JsonElement e : answer.getAsJsonArray("players")) {
			JsonObject p = e.getAsJsonObject();
			UUID uuid = UUID.fromString(p.get("uuid").getAsString());
			if (chosen != null && !chosen.equals(uuid)) {
				continue;
			}
			boolean banned = p.get("banned").getAsBoolean();
			String who = p.get("name").getAsString();
			Draw.round(g, x, y, w, 28, 7, t.raised());
			PeerView.face(g, uuid, x + 6, y + 5, 18);
			Draw.text(g, Draw.fit(who, w - 200), x + 31, y + 10, banned ? 0xFFE5484D : p.get("online").getAsBoolean() ? t.accent() : t.text());
			String has = p.get("coins").getAsString() + " coins, " + p.get("items").getAsString() + " items";
			Draw.text(g, has, x + w - 64 - Draw.width(has), y + 10, t.muted());
			s.button(g, x + w - 56, y + 5, 50, 18, chosen == null ? "Open" : "Back", FlowScreen.Kind.QUIET, () -> {
				chosen = chosen == null ? uuid : null;
				blocking = false;
				s.toTop();
			});
			y += 36;
			if (chosen != null) {
				s.button(g, x, y, w, 20, banned ? "Let them back in" : blocking ? "Really block " + who + "?" : "Block from Flow's server", blocking || banned ? FlowScreen.Kind.DANGER : FlowScreen.Kind.QUIET, () -> {
					if (banned || blocking) {
						act("admin.ban", uuid, "on", !banned);
					}
					blocking = !banned && !blocking;
				});
				return person(s, g, x, y + 28, w, uuid, who, p.get("coins").getAsInt());
			}
		}
		return y;
	}

	private void act(String what, UUID who, String key, Object value) {
		phone().send(what, "uuid", who, key, value, "search", search.text());
	}

	private int person(FlowScreen s, GuiGraphicsExtractor g, int x, int y, int w, UUID who, String called, int coins) {
		y = s.heading(g, x, y, "Coins: " + coins);
		int[] steps = {100, 1000, 10000};
		int each = (w - 16) / 3;
		for (int i = 0; i < 3; i++) {
			int more = steps[i];
			s.button(g, x + i * (each + 8), y, each, 20, "+" + more, FlowScreen.Kind.QUIET, () -> act("admin.coins", who, "amount", more));
		}
		y += 28;
		s.field(g, amount, x, y, w - 128, 20, "Another amount");
		Consumer<Integer> change = sign -> {
			if (amount.text().matches("\\d{1,8}")) {
				act("admin.coins", who, "amount", sign * Integer.parseInt(amount.text()));
				amount.set("");
			} else {
				phone().say("Type a whole number first");
			}
		};
		s.button(g, x + w - 122, y, 59, 20, "Give", FlowScreen.Kind.ACCENT, () -> change.accept(1));
		s.button(g, x + w - 59, y, 59, 20, "Take", FlowScreen.Kind.QUIET, () -> change.accept(-1));
		y = s.heading(g, x, y + 24, "Give " + called + " a cosmetic");
		s.button(g, x, y, w, 22, Icon.GIFT, "Give everything", FlowScreen.Kind.ACCENT, () -> act("admin.give", who, "id", "everything"));
		y = types(s, g, x, y + 30, w);
		boolean me = who.equals(Minecraft.getInstance().getUser().getProfileId());
		return Shelf.draw(s, g, x, y, w, ofType(), c -> me && Wardrobe.owns(c), c -> act(me && Wardrobe.owns(c) ? "admin.take" : "admin.give", who, "id", c.id));
	}

	private List<Cosmetic> ofType() {
		return Wardrobe.giftable().stream().filter(c -> type == null || c.type == type).toList();
	}

	private int types(FlowScreen s, GuiGraphicsExtractor g, int x, int y, int w) {
		Cosmetic.Type[] all = Cosmetic.Type.values();
		String[] names = new String[all.length + 1];
		names[0] = "All";
		int on = 0;
		for (int i = 0; i < all.length; i++) {
			names[i + 1] = all[i].title;
			on = all[i] == type ? i + 1 : on;
		}
		return s.choice(g, x, y, w, "", names, on, i -> type = i == 0 ? null : all[i - 1]);
	}

	// ---- news ----

	private void post() {
		if (!title.text().isBlank()) {
			phone().send("admin.news", "title", title.text(), "text", story.text());
			title.set("");
			story.set("");
		} else {
			phone().say("News needs a title");
		}
	}

	private void shout() {
		if (!shout.text().isBlank()) {
			phone().send("admin.say", "text", shout.text());
			shout.set("");
		}
	}

	private int news(FlowScreen s, GuiGraphicsExtractor g, int x, int y, int w) {
		y = s.heading(g, x, y, "Post news");
		s.field(g, title, x, y, w, 20, "Title");
		s.field(g, story, x, y + 28, w, 20, "What's new?");
		y += 56;
		if (!story.text().isBlank()) {
			// The box is one line high, so show all of it as it will look.
			y = Draw.wrap(g, story.text(), x + 7, y + 2, w - 14, s.t.muted()) + 4;
		}
		s.button(g, x, y, w, 22, Icon.NEWS, "Post to everybody", FlowScreen.Kind.ACCENT, this::post);
		y = s.heading(g, x, y + 28, "Tell everybody who is playing now");
		s.field(g, shout, x, y, w - 66, 20, "Shows on their screen for a few seconds");
		s.button(g, x + w - 60, y, 60, 20, "Send", FlowScreen.Kind.ACCENT, this::shout);
		y = s.heading(g, x, y + 26, "Posted");
		for (Board.News n : List.copyOf(Board.news())) {
			Draw.round(g, x, y, w, 24, 7, s.t.raised());
			Draw.text(g, Draw.fit(n.title(), w - 50), x + 10, y + 8, s.t.text());
			s.button(g, x + w - 27, y + 3, 22, 18, Icon.TRASH, "", FlowScreen.Kind.GHOST, () -> phone().send("admin.news.remove", "id", n.id()));
			y += 32;
		}
		return Board.news().isEmpty() ? s.note(g, x, y, w, "Nothing yet.") : y;
	}

	// ---- the shop ----

	private static void change(Consumer<Market> edit) {
		Market copy = GSON.fromJson(GSON.toJson(Board.market()), Market.class);
		edit.accept(copy);
		phone().send("admin.market", "market", GSON.toJsonTree(copy));
	}

	private static String left(long until) {
		long hours = (until - System.currentTimeMillis()) / 3_600_000 + 1;
		return hours > 48 ? hours / 24 + " more days" : hours + " more hours";
	}

	private int shop(FlowScreen s, GuiGraphicsExtractor g, int x, int y, int w) {
		Market m = Board.market();
		long now = System.currentTimeMillis();
		boolean sale = now < m.saleUntil && m.sale > 0;
		boolean boost = now < m.questBoostUntil && m.questBoost > 1;
		int[] off = {0, 10, 25, 50, 75};
		int at = 0;
		for (int i = 0; i < off.length; i++) {
			at = sale && m.sale == off[i] ? i : at;
		}
		y = s.choice(g, x, y, w, "Sale", new String[] {"None", "10%", "25%", "50%", "75%"}, at, i -> change(n -> {
			n.sale = off[i];
			n.saleUntil = i == 0 ? 0 : System.currentTimeMillis() + 3 * DAY;
		}));
		y = s.choice(g, x, y, w, "Quest coins", new String[] {"Normal", "Double", "Triple"}, boost ? m.questBoost - 1 : 0, i -> change(n -> {
			n.questBoost = i + 1;
			n.questBoostUntil = i == 0 ? 0 : System.currentTimeMillis() + DAY;
		}));
		y = s.note(g, x, y, w, "Sales run for 3 days and quest boosts for 1 day." + (sale ? " The sale has " + left(m.saleUntil) + "." : "") + (boost ? " The boost has " + left(m.questBoostUntil) + "." : ""));
		y = s.heading(g, x, y, "Seasons");
		int half = (w - 8) / 2;
		Season[] all = Season.values();
		for (int i = 0; i < all.length; i++) {
			Season season = all[i];
			boolean natural = season.on(Daily.today());
			int end = s.toggle(g, x + i % 2 * (half + 8), y, half, season.title + (natural ? " (now)" : ""), () -> season.on(Daily.today(), Board.market().seasons), () -> {
				if (natural) {
					phone().say(season.title + " is open because of the date");
				} else {
					change(n -> {
						if (!n.seasons.remove(season.name())) {
							n.seasons.add(season.name());
						}
					});
				}
			});
			y = i % 2 == 1 ? end : y;
		}
		y = s.heading(g, x, y + 2, "Prices");
		if (pricing != null) {
			Cosmetic c = pricing;
			int price = m.prices.getOrDefault(c.id, c.data.price);
			boolean hidden = m.hidden.contains(c.id);
			Draw.round(g, x, y, w, 34, 7, s.t.raised());
			Shelf.icon(g, c, x + 6, y + 4, 26);
			Draw.text(g, Draw.fit(c.data.name, w - 190), x + 38, y + 7, s.t.text());
			Draw.text(g, price + " coins" + (price == c.data.price ? "" : ", was " + c.data.price), x + 38, y + 18, s.t.muted());
			s.button(g, x + w - 146, y + 8, 30, 18, "-50", FlowScreen.Kind.QUIET, () -> change(n -> n.prices.put(c.id, Math.max(0, price - 50))));
			s.button(g, x + w - 113, y + 8, 30, 18, "+50", FlowScreen.Kind.QUIET, () -> change(n -> n.prices.put(c.id, price + 50)));
			s.button(g, x + w - 80, y + 8, 74, 18, hidden ? "Sell again" : "Stop selling", hidden ? FlowScreen.Kind.ACCENT : FlowScreen.Kind.QUIET, () -> change(n -> {
				if (!n.hidden.remove(c.id)) {
					n.hidden.add(c.id);
				}
			}));
			y += 42;
		} else {
			y = s.note(g, x, y, w, "Pick something to change its price or stop selling it.");
		}
		y = types(s, g, x, y, w);
		return Shelf.draw(s, g, x, y, w, ofType(), c -> c == pricing, c -> pricing = c);
	}
}
