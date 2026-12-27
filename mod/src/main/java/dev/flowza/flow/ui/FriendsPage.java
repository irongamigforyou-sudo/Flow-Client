package dev.flowza.flow.ui;

import com.google.gson.JsonArray;
import dev.flowza.flow.FlowClient;
import dev.flowza.flow.cosmetics.Catalog;
import dev.flowza.flow.cosmetics.Cosmetic;
import dev.flowza.flow.cosmetics.Wardrobe;
import dev.flowza.flow.phone.PeerView;
import dev.flowza.flow.phone.PhoneClient;
import dev.flowza.flow.phone.PhoneScreen;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;

/** Who is online and where, with joining, calling, presents and trades. */
final class FriendsPage extends Page {
	private final Field name = new Field(16, this::add);
	private UUID dealing;
	private final Set<Cosmetic> give = new LinkedHashSet<>();
	private final Set<Cosmetic> want = new LinkedHashSet<>();
	private UUID removing;

	FriendsPage() {
		super("Friends", Icon.PEOPLE);
	}

	private void add(String who) {
		FlowClient.phone().addFriend(who);
		name.set("");
	}

	@Override
	public int draw(FlowScreen s, GuiGraphicsExtractor g, int x, int y, int w) {
		PhoneClient phone = FlowClient.phone();
		if (!phone.online()) {
			return s.note(g, x, y, w, phone.state() + ". Friends, presents and trades need Flow's server.");
		}
		PhoneClient.Friend with = phone.friends().stream().filter(f -> f.uuid().equals(dealing)).findFirst().orElse(null);
		return with == null ? list(s, g, x, y, w, phone) : deal(s, g, x, y, w, phone, with);
	}

	private int list(FlowScreen s, GuiGraphicsExtractor g, int x, int y, int w, PhoneClient phone) {
		Theme t = s.t;
		s.field(g, name, x, y, w - 86, 20, "A friend's Minecraft name");
		s.button(g, x + w - 80, y, 80, 20, Icon.PLUS, "Add friend", FlowScreen.Kind.ACCENT, () -> add(name.text()));
		y += 30;
		for (PhoneClient.Friend f : List.copyOf(phone.requests())) {
			Draw.round(g, x, y, w, 28, 7, t.raised());
			PeerView.face(g, f.uuid(), x + 6, y + 5, 18);
			Draw.text(g, Draw.fit(f.name() + " wants to be friends", w - 130), x + 31, y + 10, t.text());
			s.button(g, x + w - 92, y + 5, 42, 18, "Yes", FlowScreen.Kind.ACCENT, () -> phone.toPerson("friend.accept", f.uuid()));
			s.button(g, x + w - 46, y + 5, 40, 18, "No", FlowScreen.Kind.QUIET, () -> phone.toPerson("friend.remove", f.uuid()));
			y += 36;
		}
		for (PhoneClient.Trade trade : List.copyOf(phone.trades())) {
			Draw.round(g, x, y, w, 62, 7, t.raised());
			Draw.text(g, Draw.fit(trade.name() + " offers a trade", w - 130), x + 10, y + 7, t.text());
			s.button(g, x + w - 92, y + 4, 42, 16, "Trade", FlowScreen.Kind.ACCENT, () -> phone.send("trade.answer", "id", trade.id(), "yes", true));
			s.button(g, x + w - 46, y + 4, 40, 16, "No", FlowScreen.Kind.QUIET, () -> phone.send("trade.answer", "id", trade.id(), "yes", false));
			int half = w / 2;
			Draw.text(g, "You get", x + 10, y + 24, t.muted());
			Draw.text(g, "You give", x + half + 4, y + 24, t.muted());
			icons(g, trade.give(), x + 8, y + 34, half - 12);
			icons(g, trade.want(), x + half + 2, y + 34, half - 12);
			y += 70;
		}
		if (phone.friends().isEmpty()) {
			return s.note(g, x, y, w, "No friends here yet. Add somebody who also plays with Flow Client.");
		}
		for (PhoneClient.Friend f : List.copyOf(phone.friends())) {
			Draw.round(g, x, y, w, 32, 7, t.raised());
			PeerView.face(g, f.uuid(), x + 7, y + 6, 20);
			Draw.block(g, x + 27, y + 26, 9, t.raised());
			Draw.block(g, x + 27, y + 26, 6, f.online() ? 0xFF3DD68C : t.key());
			boolean join = f.online() && !f.server().isEmpty() && !f.here();
			int right = x + w - 6;
			boolean sure = f.uuid().equals(removing);
			s.button(g, right - (sure ? 52 : 20), y + 7, sure ? 52 : 20, 18, sure ? null : Icon.CLOSE, sure ? "Remove?" : "", sure ? FlowScreen.Kind.DANGER : FlowScreen.Kind.GHOST, () -> {
				if (sure) {
					phone.toPerson("friend.remove", f.uuid());
				}
				removing = sure ? null : f.uuid();
			});
			right -= sure ? 56 : 23;
			s.button(g, right - 22, y + 7, 22, 18, Icon.GIFT, "", FlowScreen.Kind.QUIET, () -> {
				dealing = f.uuid();
				give.clear();
				want.clear();
				s.toTop();
			});
			right -= 25;
			if (f.online()) {
				s.button(g, right - 22, y + 7, 22, 18, Icon.PHONE, "", FlowScreen.Kind.QUIET, () -> {
					phone.toPerson("call.start", f.uuid());
					Minecraft.getInstance().gui.setScreen(new PhoneScreen(s));
				});
				right -= 25;
			}
			if (join) {
				s.button(g, right - 40, y + 7, 40, 18, "Join", FlowScreen.Kind.ACCENT, () -> join(f.server()));
				right -= 43;
			}
			int room = right - x - 40;
			Draw.text(g, Draw.fit(f.name(), room), x + 37, y + 7, t.text());
			Draw.text(g, Draw.fit(f.here() ? "Here with you" : f.online() ? f.status() : "Offline", room), x + 37, y + 18, f.here() ? t.accent() : t.muted());
			y += 40;
		}
		return y;
	}

	private static void icons(GuiGraphicsExtractor g, List<String> ids, int x, int y, int w) {
		int i = 0;
		for (Cosmetic c : ids.stream().map(Catalog::get).filter(Objects::nonNull).toList()) {
			Shelf.icon(g, c, x + i++ * Math.min(25, w / ids.size()), y, 24);
		}
	}

	private static void join(String address) {
		Minecraft mc = Minecraft.getInstance();
		if (!ServerAddress.isValidAddress(address)) {
			FlowClient.phone().say("That server address doesn't look right");
			return;
		}
		if (mc.level != null) {
			mc.disconnectFromWorld(ClientLevel.DEFAULT_QUIT_MESSAGE);
		}
		ConnectScreen.startConnecting(new TitleScreen(), mc, ServerAddress.parseString(address), new ServerData(address, address, ServerData.Type.OTHER), false, null);
	}

	// ---- presents and trades ----

	private int deal(FlowScreen s, GuiGraphicsExtractor g, int x, int y, int w, PhoneClient phone, PhoneClient.Friend f) {
		s.button(g, x, y, 50, 18, "Back", FlowScreen.Kind.QUIET, () -> dealing = null);
		Draw.text(g, Draw.fit("Trading with " + f.name(), w - 60), x + 58, y + 5, s.t.text());
		y += 28;
		List<Cosmetic> mine = Wardrobe.tradeable();
		give.retainAll(mine);
		y = s.heading(g, x, y, "You give");
		y = mine.isEmpty() ? s.note(g, x, y, w, "Only things you bought can be given away.") : Shelf.draw(s, g, x, y, w, mine, give::contains, c -> flip(give, c));
		y = s.heading(g, x, y, "You get");
		List<String> ids = phone.itemsOf(f.uuid());
		List<Cosmetic> theirs = ids == null ? List.of() : ids.stream().map(Catalog::get).filter(c -> c != null && !Wardrobe.owns(c)).toList();
		want.retainAll(theirs);
		y = ids == null ? s.note(g, x, y, w, "Looking...") : theirs.isEmpty() ? s.note(g, x, y, w, f.name() + " has nothing you don't have yet.")
			: Shelf.draw(s, g, x, y, w, theirs, want::contains, c -> flip(want, c));
		if (give.isEmpty()) {
			return s.note(g, x, y, w, "Pick something you give. Leave the other side empty to make it a present.");
		}
		boolean present = want.isEmpty();
		s.button(g, x, y, w, 24, present ? Icon.GIFT : Icon.FLIP, present ? "Give " + names(give) + " to " + f.name() : "Offer " + names(give) + " for " + names(want), FlowScreen.Kind.ACCENT, () -> {
			if (present) {
				give.forEach(c -> phone.send("gift", "uuid", f.uuid(), "id", c.id));
			} else {
				phone.send("trade.offer", "uuid", f.uuid(), "give", ids(give), "want", ids(want));
			}
			dealing = null;
		});
		return y + 30;
	}

	private static void flip(Set<Cosmetic> set, Cosmetic c) {
		if (!set.remove(c) && set.size() < 6) {
			set.add(c);
		}
	}

	private static String names(Set<Cosmetic> items) {
		return items.size() == 1 ? items.iterator().next().data.name : items.size() + " items";
	}

	private static JsonArray ids(Set<Cosmetic> items) {
		JsonArray ids = new JsonArray();
		items.forEach(c -> ids.add(c.id));
		return ids;
	}
}
