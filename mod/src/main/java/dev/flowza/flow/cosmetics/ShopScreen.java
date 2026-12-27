package dev.flowza.flow.cosmetics;

import dev.flowza.flow.FlowClient;
import dev.flowza.flow.ui.Backdrop;
import dev.flowza.flow.ui.Draw;
import dev.flowza.flow.ui.Field;
import dev.flowza.flow.ui.Theme;
import dev.flowza.flow.social.Quests;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;

/** The cosmetics shop, everything you own, and the place to make your own. */
public final class ShopScreen extends Screen {
	private static final int RED = 0xFFE5484D;
	private Theme t = Theme.get();
	private static final String[] TABS = {"Shop", "My items", "Make your own"};
	private static final int CARD_H = 70;

	private record Spot(int x, int y, int w, int h, Runnable action) {
		boolean has(double mx, double my) {
			return mx >= x && my >= y && mx < x + w && my < y + h;
		}
	}

	private static int tab;
	private static Cosmetic.Type type;

	private final Screen parent;
	private final List<Spot> spots = new ArrayList<>();
	private Cosmetic picked;
	private final Field name = new Field(24, text -> naming = false);
	private boolean naming;
	/** What has been tried on since the game started. */
	private static final Set<String> tried = new HashSet<>();
	private double scroll;
	private int contentHeight;
	private int side;
	private int gridX;
	private int gridY;
	private int gridW;
	private int gridH;
	private int mouseX;
	private int mouseY;
	private float turn = 205;
	private float turnTo = 205;
	private boolean turning;
	private float tilt = Person.LEVEL;
	private float tiltTo = Person.LEVEL;
	/** How close you look at yourself. */
	private float zoom = 1;
	private float zoomTo = 1;
	private float shownCoins = Wardrobe.coins();
	private long last = Util.getMillis();
	private long deleteAsked;
	private String message = "";
	private long messageUntil;

	public ShopScreen(Screen parent) {
		super(Component.literal("Cosmetics"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		side = Math.clamp(width * 28 / 100, 116, 190);
		gridX = side + 32;
		gridY = 70;
		gridW = width - gridX - 24;
		gridH = height - gridY - 18;
		pick(picked);
	}

	private boolean editing() {
		return tab == 2 && picked != null && Catalog.isOwn(picked.id);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float a) {
		Backdrop.behindMenu(g, width, height, mx, my);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float a) {
		t = Theme.get();
		mouseX = mx;
		mouseY = my;
		spots.clear();
		Field.listen(this, naming);
		long now = Util.getMillis();
		float step = Math.min(1, (now - last) / 1000f);
		last = now;
		shownCoins += (Wardrobe.coins() - shownCoins) * Math.min(1, step * 9);
		if (Math.abs(shownCoins - Wardrobe.coins()) < 1) {
			shownCoins = Wardrobe.coins();
		}
		zoom += (zoomTo - zoom) * Math.min(1, step * 12);
		if (!turning) {
			turn += (turnTo - turn) * Math.min(1, step * 7);
			tilt += (tiltTo - tilt) * Math.min(1, step * 7);
		}
		// The shop may have changed online since this one was picked.
		if (picked != null && Catalog.get(picked.id) != picked) {
			pick(Catalog.get(picked.id));
		}

		Draw.panel(g, gridX - 12, 10, width - gridX + 2, height - 20, t.panel(), t.key());
		grid(g, now);
		header(g);
		left(g, now);
		super.extractRenderState(g, mx, my, a);
	}

	private boolean on(int x, int y, int w, int h) {
		return mouseX >= x && mouseY >= y && mouseX < x + w && mouseY < y + h;
	}

	// ---- top ----

	private void header(GuiGraphicsExtractor g) {
		int x = gridX;
		for (int i = 0; i < TABS.length; i++) {
			int index = i;
			int w = Draw.width(TABS[i]) + 18;
			Draw.button(g, x, 19, w, 18, tab == i ? t.accent() : t.raised(), on(x, 19, w, 18));
			Draw.center(g, TABS[i], x + w / 2, 24, tab == i ? t.onAccent() : t.text());
			spots.add(new Spot(x, 19, w, 18, () -> {
				tab = index;
				scroll = 0;
				pick(null);
			}));
			x += w + 8;
		}
		String coins = Integer.toString(Math.round(shownCoins));
		int w = Draw.width(coins) + 26;
		int cx = width - 20 - w;
		if (cx > x) {
			coin(g, cx + 6, 23);
			Draw.text(g, coins, cx + 20, 24, t.text());
		}
		x = gridX;
		List<Cosmetic.Type> types = new ArrayList<>(List.of(Cosmetic.Type.values()));
		types.addFirst(null);
		// Spread out as far as the room allows.
		int words = types.stream().mapToInt(k -> Draw.width(k == null ? "All" : k.title)).sum();
		int pad = gridW < 330 ? 6 : 12;
		int apart = Math.clamp((gridW - words - pad * types.size()) / (types.size() - 1), 1, 10);
		for (Cosmetic.Type kind : types) {
			String label = kind == null ? "All" : kind.title;
			int tw = Draw.width(label) + pad;
			boolean chosen = kind == type;
			if (chosen || on(x, 45, tw, 16)) {
				Draw.round(g, x, 45, tw, 16, 5, chosen ? t.key() : t.raised());
			}
			Draw.center(g, label, x + tw / 2, 49, chosen ? t.text() : t.muted());
			spots.add(new Spot(x, 45, tw, 16, () -> {
				type = kind;
				scroll = 0;
			}));
			x += tw + apart;
		}
	}

	private void coin(GuiGraphicsExtractor g, int x, int y) {
		Draw.coin(g, x, y, 1);
	}

	// ---- the cards ----

	private void grid(GuiGraphicsExtractor g, long now) {
		g.enableScissor(gridX, gridY, gridX + gridW, gridY + gridH);
		int y = gridY - (int) scroll;
		int start = y;
		if (tab == 0) {
			if (type == null) {
				y = title(g, "Today only, a quarter off", y);
				y = cards(g, Wardrobe.today(), 3, y, now) + 8;
			}
			List<Cosmetic> sold = Catalog.ofType(Catalog.shop(), type).stream().filter(Wardrobe::sold).toList();
			List<Cosmetic> seasonal = sold.stream().filter(c -> c.season != null).toList();
			if (!seasonal.isEmpty()) {
				y = title(g, "Only for " + seasonal.stream().map(c -> c.season.title).distinct().collect(java.util.stream.Collectors.joining(" and ")), y);
				y = cards(g, seasonal, columns(), y, now) + 8;
			}
			if (type == null) {
				y = title(g, "Everything", y);
			}
			y = cards(g, sold.stream().filter(c -> c.season == null).toList(), columns(), y, now);
		} else if (tab == 1) {
			List<Cosmetic> all = new ArrayList<>(Catalog.own());
			// Something you published is already in the list as your own.
			Catalog.shop().stream().filter(c -> Wardrobe.owns(c) && all.stream().noneMatch(own -> Catalog.shopId(own).equals(c.id))).toList().forEach(all::add);
			List<Cosmetic> shown = Catalog.ofType(all, type);
			if (shown.isEmpty()) {
				y = text(g, "Nothing here yet. Finish the daily quests in the Flow menu to earn coins.", y + 4);
			}
			y = cards(g, shown, columns(), y, now);
		} else {
			y = make(g, y, now);
		}
		contentHeight = y - start;
		g.disableScissor();
		int hidden = contentHeight - gridH;
		scroll = Math.clamp(scroll, 0, Math.max(0, hidden));
		if (hidden > 0) {
			int bar = Math.max(14, gridH * gridH / contentHeight);
			Draw.round(g, width - 16, gridY + (int) ((gridH - bar) * scroll / hidden), 3, bar, 1, t.key());
		}
		// Cards scrolled out of sight must not be clickable.
		spots.removeIf(s -> s.y + s.h <= gridY || s.y >= gridY + gridH);
	}

	private int title(GuiGraphicsExtractor g, String text, int y) {
		Draw.text(g, text, gridX, y + 2, t.text());
		return y + 18;
	}

	private int text(GuiGraphicsExtractor g, String text, int y) {
		for (var line : Draw.lines(text, gridW - 4)) {
			Draw.text(g, line, gridX, y, t.muted());
			y += 11;
		}
		return y + 4;
	}

	private int columns() {
		return Math.max(2, (gridW + 8) / 84);
	}

	private int cards(GuiGraphicsExtractor g, Collection<Cosmetic> all, int columns, int y, long now) {
		int w = (gridW - (columns - 1) * 8) / columns;
		int i = 0;
		for (Cosmetic c : all) {
			int x = gridX + i % columns * (w + 8);
			int top = y + i / columns * (CARD_H + 8);
			i++;
			if (top + CARD_H < gridY || top > gridY + gridH) {
				continue;
			}
			card(g, c, x, top, w, now);
		}
		return y + (i + columns - 1) / columns * (CARD_H + 8);
	}

	private void card(GuiGraphicsExtractor g, Cosmetic c, int x, int y, int w, long now) {
		boolean hot = on(x, y, w, CARD_H) && mouseY >= gridY;
		boolean chosen = c == picked;
		if (chosen) {
			Draw.round(g, x - 1, y - 1, w + 2, CARD_H + 2, 6, t.accent());
		}
		Draw.round(g, x, y, w, CARD_H, 5, hot || chosen ? t.key() : t.raised());
		int size = 34 + (hot ? 2 : 0);
		g.blit(RenderPipelines.GUI_TEXTURED, c.icon(), x + (w - size) / 2, y + 22 - size / 2, 0, 0, size, size, 96, 96, 96, 96);
		Draw.center(g, Draw.fit(c.data.name, w - 8), x + w / 2, y + 43, t.text());
		boolean owned = Wardrobe.owns(c);
		String note = Wardrobe.wears(c) && owned ? "Wearing" : owned ? "Owned" : Integer.toString(Wardrobe.price(c));
		int nw = Draw.width(note);
		if (owned) {
			Draw.center(g, note, x + w / 2, y + 56, Wardrobe.wears(c) ? t.accent() : t.muted());
		} else {
			coin(g, x + (w - nw) / 2 - 7, y + 55);
			Draw.text(g, note, x + (w - nw) / 2 + 6, y + 56, Wardrobe.coins() >= Wardrobe.price(c) ? t.text() : t.muted());
		}
		Draw.round(g, x + 5, y + 5, 5, 5, 2, c.rarity.color);
		spots.add(new Spot(x, y, w, CARD_H, () -> pick(c)));
	}

	void pick(Cosmetic c) {
		picked = c;
		deleteAsked = 0;
		message = "";
		if (c != null) {
			if (tried.add(c.id)) {
				Quests.best("outfit", tried.size());
			}
			boolean behind = c.type == Cosmetic.Type.CAPE || c.type == Cosmetic.Type.WINGS || c.type == Cosmetic.Type.BACK;
			turnTo = behind ? 25 : 205;
			name.set(c.data.name);
		}
	}

	// ---- the player on the left ----

	private void left(GuiGraphicsExtractor g, long now) {
		int x = 10;
		int h = height - 20;
		Draw.panel(g, x, 10, side, h, t.panel(), t.key());
		int info = editing() ? 126 : 82;
		int bottom = 10 + h - info;
		List<Cosmetic> worn = new ArrayList<>(Wardrobe.mine());
		if (picked != null) {
			worn.removeIf(c -> c.type == picked.type);
			worn.add(picked);
		}
		int room = bottom - 14;
		// Leaves room for wings and tall hats until you zoom in.
		float scale = Math.min(room / 2.9f, side / (worn.stream().anyMatch(c -> c.type == Cosmetic.Type.WINGS) ? 3.05f : 2.35f)) * zoom;
		int reachX = side / 2 + 40;
		int reachY = room / 2 + 40;
		int middleX = x + side / 2;
		int middleY = 12 + room / 2;
		g.enableScissor(x + 1, 11, x + side - 1, bottom);
		Person.draw(g, worn, middleX - reachX, middleY - reachY, middleX + reachX, middleY + reachY, scale, turn, tilt);
		g.disableScissor();
		String[] tools = {"-", "+", "Reset"};
		int tx = x + side - 84;
		for (int i = 0; i < tools.length; i++) {
			int which = i;
			int tw = i == 2 ? 38 : 14;
			button(g, tx, 18, tw, 14, tools[i], t.raised(), t.text(), () -> {
				if (which == 2) {
					zoomTo = 1;
					tiltTo = Person.LEVEL;
					// Back to the front, the short way around.
					turnTo = turn + (float) Math.IEEEremainder(205 - turn, 360);
				} else {
					zoom(which == 0 ? 0.8f : 1.25f);
				}
			});
			tx += tw + 5;
		}
		g.fill(x + 1, bottom, x + side - 1, bottom + 1, t.key());
		int y = bottom + 11;
		String said = message(now);
		if (picked == null) {
			Draw.text(g, Draw.fit(minecraft.getUser().getName(), side - 16), x + 8, y, t.text());
			for (var line : Draw.lines((said.isEmpty() ? "Drag to rotate, scroll to zoom." : said), side - 16)) {
				y += 12;
				Draw.text(g, line, x + 8, y, t.muted());
			}
			return;
		}
		boolean owned = Wardrobe.owns(picked);
		if (editing()) {
			edit(g, x + 8, y, side - 16, now);
		} else {
			Draw.text(g, Draw.fit(picked.data.name, side - 16), x + 8, y, t.text());
			String kind = picked.rarity.name().charAt(0) + picked.rarity.name().substring(1).toLowerCase(Locale.ROOT);
			Draw.text(g, Draw.fit(said.isEmpty() ? kind : said, side - 16), x + 8, y + 14, said.isEmpty() ? picked.rarity.color : t.text());
		}
		int by = height - 10 - 34;
		boolean wearing = owned && Wardrobe.wears(picked);
		String label = wearing ? "Take off" : owned ? "Wear" : "Buy for " + Wardrobe.price(picked) + " Coins";
		boolean able = owned || Wardrobe.coins() >= Wardrobe.price(picked);
		button(g, x + 8, by, side - 16, 24, label, !able ? t.raised() : wearing ? t.key() : t.accent(), able ? 0xFFFFFFFF : t.muted(), this::act);
	}

	private void button(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, int color, int ink, Runnable action) {
		Draw.button(g, x, y, w, h, color, on(x, y, w, h));
		Draw.center(g, Draw.fit(label, w - 6), x + w / 2, y + (h - 8) / 2, ink);
		spots.add(new Spot(x, y, w, h, action));
	}

	private void zoom(float by) {
		zoomTo = Math.clamp(zoomTo * by, 0.5f, 4);
	}

	void act() {
		if (picked == null) {
			return;
		}
		if (Wardrobe.owns(picked)) {
			boolean on = !Wardrobe.wears(picked);
			Wardrobe.wear(picked, on);
		} else if (Wardrobe.buy(picked)) {
			Wardrobe.wear(picked, true);
			say("It's yours");
		} else {
			say(Wardrobe.price(picked) - Wardrobe.coins() + " coins to go");
		}
	}

	// ---- making your own ----

	private int make(GuiGraphicsExtractor g, int y, long now) {
		Draw.round(g, gridX, y, gridW, 58, 6, t.raised());
		Draw.center(g, Draw.fit("Drop a file on this window", gridW - 10), gridX + gridW / 2, y + 9, t.text());
		Draw.center(g, Draw.fit("A picture becomes a cape", gridW - 10), gridX + gridW / 2, y + 25, t.muted());
		Draw.center(g, Draw.fit("A Blockbench model becomes a hat or wings", gridW - 10), gridX + gridW / 2, y + 38, t.muted());
		y += 66;
		button(g, gridX, y, gridW, 18, "Open my cosmetics folder", t.raised(), t.text(), this::openFolder);
		y += 30;
		List<Cosmetic> own = Catalog.ofType(Catalog.own(), type);
		if (!own.isEmpty()) {
			y = title(g, "Made by you", y);
		}
		return cards(g, own, columns(), y, now);
	}

	private void edit(GuiGraphicsExtractor g, int x, int y, int w, long now) {
		String said = message(now);
		Draw.text(g, Draw.fit(said.isEmpty() ? "Name" : said, w), x, y, said.isEmpty() ? t.muted() : t.text());
		name.draw(g, t, x, y + 11, w, 16, "Name", naming);
		spots.add(new Spot(x, y + 11, w, 16, () -> naming = true));
		int half = (w - 4) / 2;
		int row = y + 31;
		boolean model = picked.type != Cosmetic.Type.CAPE;
		button(g, x, row, half, 15, model ? picked.type.title : "Cape", t.raised(), model ? t.text() : t.muted(), () -> {
			if (model) {
				Cosmetic.Type[] all = {Cosmetic.Type.HAT, Cosmetic.Type.FACE, Cosmetic.Type.WINGS, Cosmetic.Type.BACK, Cosmetic.Type.PET};
				picked.data.type = all[(List.of(all).indexOf(picked.type) + 1) % all.length].name().toLowerCase(Locale.ROOT);
				keep();
			}
		});
		int[] prices = {150, 300, 400, 900, 2000};
		button(g, x + half + 4, row, w - half - 4, 15, picked.data.price + " coins", t.raised(), t.second(), () -> {
			int next = 0;
			while (next < prices.length && prices[next] <= picked.data.price) {
				next++;
			}
			picked.data.price = prices[next % prices.length];
			picked.data.rarity = picked.data.price >= 2000 ? "legendary" : picked.data.price >= 900 ? "epic" : picked.data.price >= 300 ? "rare" : "common";
			keep();
		});
		row += 20;
		String online = Catalog.shopId(picked);
		boolean listed = Catalog.isOnline(online);
		button(g, x, row, half, 15, listed ? "Unlist" : "Publish", t.raised(), Catalog.canPublish() ? t.text() : t.muted(), () -> {
			if (!Catalog.canPublish()) {
				say("Needs your call server");
			} else {
				FlowClient.phone().publish(online, listed ? null : picked.json());
				say(listed ? "Taking it out..." : "Adding it...");
			}
		});
		boolean sure = now - deleteAsked < 3000;
		button(g, x + half + 4, row, w - half - 4, 15, sure ? "Really?" : "Delete", sure ? RED : t.raised(), t.text(), () -> {
			if (Util.getMillis() - deleteAsked < 3000) {
				try {
					Catalog.deleteOwn(picked);
					pick(null);
				} catch (IOException e) {
					say("Could not delete it");
				}
			} else {
				deleteAsked = Util.getMillis();
			}
		});
	}

	/** Saves the picked creation after a change. */
	private void keep() {
		try {
			boolean worn = Wardrobe.wears(picked);
			if (worn) {
				Wardrobe.wear(picked, false);
			}
			picked = Catalog.saveOwn(picked.id, picked.data);
			if (worn) {
				Wardrobe.wear(picked, true);
			}
		} catch (IOException e) {
			FlowClient.LOG.warn("Could not save {}", picked.id, e);
			say("Could not save it");
		}
	}

	private void openFolder() {
		try {
			Files.createDirectories(Catalog.MINE);
			// Windows opens folders with Explorer; Minecraft itself only opens links and its own folders.
			String opener = switch (Util.getPlatform()) {
				case WINDOWS -> "explorer.exe";
				case OSX -> "open";
				default -> "xdg-open";
			};
			new ProcessBuilder(opener, Catalog.MINE.toAbsolutePath().toString()).start();
		} catch (IOException e) {
			FlowClient.LOG.warn("Could not open {}", Catalog.MINE, e);
			say("Could not open the folder");
		}
	}

	@Override
	public void onFilesDrop(List<Path> files) {
		tab = 2;
		type = null;
		scroll = 0;
		for (Path file : files) {
			try {
				Cosmetic.Data data = Maker.read(file);
				Cosmetic made = Catalog.saveOwn(Catalog.freeId(data.name), data);
				pick(made);
				say("Made " + made.data.name);
			} catch (IOException | RuntimeException e) {
				FlowClient.LOG.warn("Could not make a cosmetic from {}", file, e);
				pick(null);
				say(e instanceof IOException && e.getMessage() != null ? e.getMessage() : "That file didn't work");
			}
		}
	}

	private void say(String text) {
		message = text;
		messageUntil = Util.getMillis() + 5000;
	}

	private String message(long now) {
		return now < messageUntil ? message : FlowClient.phone() == null ? "" : FlowClient.phone().notice();
	}

	// ---- input ----

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		naming = false;
		for (Spot s : new ArrayList<>(spots)) {
			if (s.has(event.x(), event.y())) {
				s.action.run();
				return true;
			}
		}
		turning = event.x() < side + 10;
		return turning;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (turning) {
			turn -= (float) dx * 1.6f;
			turnTo = turn;
			tilt = tiltTo = Person.tilted(tilt, dy);
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		turning = false;
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		if (x < side + 10) {
			zoom(scrollY > 0 ? 1.12f : 1 / 1.12f);
			return true;
		}
		scroll = Math.clamp(scroll - scrollY * 24, 0, Math.max(0, contentHeight - gridH));
		return true;
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (!naming) {
			return super.charTyped(event);
		}
		name.typed(event);
		rename();
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (naming && name.key(event)) {
			rename();
			return true;
		}
		return super.keyPressed(event);
	}

	private void rename() {
		if (editing() && !name.text().isBlank() && !name.text().equals(picked.data.name)) {
			picked.data.name = name.text();
			keep();
		}
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(parent);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}