package dev.flowza.flow.phone;

import dev.flowza.flow.FlowClient;
import dev.flowza.flow.ui.Backdrop;
import dev.flowza.flow.ui.Draw;
import dev.flowza.flow.ui.Field;
import dev.flowza.flow.ui.FlowMenuScreen;
import dev.flowza.flow.ui.Icon;
import dev.flowza.flow.ui.Theme;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;

/** The phone in the player's hand. The world keeps running behind it. */
public final class PhoneScreen extends Screen {
	private enum Page {
		HOME, FRIENDS, CHAT, CALL, SNAKE, SETUP
	}

	private record Tap(int x, int y, int w, int h, Runnable action) {
		boolean has(double mx, double my) {
			return mx >= x && my >= y && mx < x + w && my < y + h;
		}
	}

	private static final int W = 148;
	private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("h:mm", Locale.ENGLISH);
	private static final Snake SNAKE = new Snake();

	private final Screen parent;
	private final List<Tap> taps = new ArrayList<>();
	private Page page = Page.HOME;
	private UUID chatWith;
	private boolean adding;
	private final Field input = new Field(200, text -> submit());
	private PeerView self;
	private double scroll;
	private int left;
	private int top;
	private int height0;
	private int mx;
	private int my;
	private float slide = 1;
	private boolean writing;

	public PhoneScreen(Screen parent) {
		super(Component.literal("Phone"));
		this.parent = parent;
	}

	private PhoneClient phone() {
		return FlowClient.phone();
	}

	@Override
	protected void init() {
		height0 = Math.clamp(height - 14, 170, 262);
		left = minecraft.level == null ? (width - W) / 2 : width - W - Math.min(40, width / 12);
		top = (height - height0) / 2;
		if (phone().inCall()) {
			page = Page.CALL;
		}
		show(page);
	}

	private void show(Page next) {
		page = next;
		scroll = 0;
		writing = page == Page.CHAT || page == Page.SETUP || page == Page.FRIENDS && adding;
	}

	// ---- drawing ----

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
		if (minecraft.level == null) {
			Backdrop.behindMenu(g, width, height, mouseX, mouseY);
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
		super.extractRenderState(g, mouseX, mouseY, a);
		mx = mouseX;
		my = mouseY;
		taps.clear();
		Field.listen(this, writing);
		Theme t = Theme.get();
		slide *= 0.7f;
		int rest = (height - height0) / 2;
		top = rest + (int) (slide * 40);

		Draw.round(g, left - 4, top - 4, W + 8, height0 + 8, 18, 0xFF101010);
		Draw.round(g, left, top, W, height0, 14, t.panel());
		if (page != Page.CALL && phone().inCall() && phone().firstPeer() != null) {
			Draw.round(g, left + 30, top + 3, W - 60, 11, 5, t.accent());
			Draw.center(g, "Back to call", left + W / 2, top + 5, t.onAccent());
			taps.add(new Tap(left + 30, top + 3, W - 60, 11, () -> show(Page.CALL)));
		}
		if (page == Page.CALL && !phone().inCall() && waitForCall == 0) {
			show(Page.HOME);
		}
		if (phone().incoming() != null) {
			ringing(g, t);
		} else {
			switch (page) {
				case HOME -> home(g, t);
				case FRIENDS -> friends(g, t);
				case CHAT -> chat(g, t);
				case CALL -> call(g, t);
				case SNAKE -> {
					header(g, t, "Snake");
					SNAKE.draw(g, t, left + 6, top + 30, W - 12, height0 - 48);
				}
				case SETUP -> setup(g, t);
			}
		}
		String notice = phone().notice();
		if (!notice.isEmpty()) {
			var lines = Draw.lines((notice), W - 32);
			int h = Math.min(3, lines.size()) * 10 + 8;
			Draw.round(g, left + 8, top + 18, W - 16, h, 7, t.deep());
			for (int i = 0; i < Math.min(3, lines.size()); i++) {
				Draw.text(g, lines.get(i), left + 16, top + 23 + i * 10, t.text());
			}
		}
		if (page != Page.HOME) {
			int x = left + W / 2 - 18;
			int y = top + height0 - 6;
			Draw.round(g, x, y, 36, 3, 1, page == Page.CALL ? 0xFFFFFFFF : t.muted());
			taps.add(new Tap(x - 8, y - 3, 52, 9, () -> show(Page.HOME)));
		}
	}

	private void header(GuiGraphicsExtractor g, Theme t, String title) {
		Draw.text(g, Draw.fit(title, W - 40), left + 14, top + 18, t.text());
	}

	private void home(GuiGraphicsExtractor g, Theme t) {
		wallpaper(g, t);
		Draw.big(g, LocalTime.now().format(CLOCK), left + 14, top + 21, 3.2f, t.text());
		boolean on = phone().online();
		Draw.round(g, left + 14, top + 56, 5, 5, 2, on ? t.accent() : t.muted());
		Draw.text(g, Draw.fit(on ? "Online as " + minecraft.getUser().getName() : phone().state(), W - 38), left + 23, top + 55,
			t.muted());

		int y = top + 76;
		int space = height0 - 76 - 16;
		int tall = (space - 20) / 3;
		int half = (W - 34) / 2;
		int unread = phone().unreadTotal() + phone().requests.size();
		app(g, t, "Friends", Icon.PEOPLE, left + 12, y, W - 24, tall, t.accent(), () -> show(Page.FRIENDS));
		if (unread > 0) {
			Draw.round(g, left + W - 32, y + 6, 15, 13, 4, t.text());
			Draw.center(g, unread > 9 ? "9+" : "" + unread, left + W - 24, y + 9, t.panel());
		}
		y += tall + 10;
		app(g, t, "Snake", Icon.SNAKE, left + 12, y, half, tall, t.key(), () -> show(Page.SNAKE));
		app(g, t, "Photo", Icon.CAMERA, left + 22 + half, y, half, tall, t.key(), this::photo);
		y += tall + 10;
		app(g, t, "Setup", Icon.SLIDERS, left + 12, y, half, tall, t.key(), this::openSetup);
		app(g, t, "Style", Icon.BRUSH, left + 22 + half, y, half, tall, t.key(), () -> minecraft.gui.setScreen(new FlowMenuScreen(this)));
	}

	private void app(GuiGraphicsExtractor g, Theme t, String name, Icon icon, int x, int y, int w, int h, int color, Runnable open) {
		Tap tap = new Tap(x, y, w, h, open);
		Draw.button(g, x, y, w, h, color, tap.has(mx, my));
		Draw.icon(g, icon, x + w / 2f, y + h / 2f - 6, 17, Theme.on(color));
		Draw.center(g, name, x + w / 2, y + h / 2 + 4, Theme.on(color));
		taps.add(tap);
	}

	private void wallpaper(GuiGraphicsExtractor g, Theme t) {
		Draw.waves(g, left + 3, top + height0 - 12, W - 6, height0 / 2, t.backWave(), t.frontWave());
	}

	private void photo() {
		if (minecraft.level != null) {
			FlowClient.camera().takePhoto(() -> phone().say("Photo saved to your screenshots"));
		} else {
			phone().say("Join a world to take a photo");
		}
	}

	private void friends(GuiGraphicsExtractor g, Theme t) {
		header(g, t, "Friends");
		Tap add = new Tap(left + W - 34, top + 14, 20, 15, () -> {
			adding = !adding;
			input.set("");
			show(Page.FRIENDS);
		});
		Draw.button(g, add.x, add.y, add.w, add.h, t.accent(), add.has(mx, my));
		Draw.center(g, adding ? "x" : "+", add.x + 10, add.y + 2, t.onAccent());
		taps.add(add);
		int bottom = top + height0 - (adding ? 34 : 14);
		int y = top + 42 - (int) scroll;
		g.enableScissor(left, top + 34, left + W, bottom);
		for (PhoneClient.Friend f : phone().requests) {
			PeerView.face(g, f.uuid(), left + 12, y + 2, 16);
			Draw.text(g, Draw.fit(f.name(), 60), left + 33, y + 6, t.text());
			small(g, t, "Yes", left + W - 60, y + 2, true, () -> phone().toPerson("friend.accept", f.uuid()));
			small(g, t, "No", left + W - 34, y + 2, false, () -> phone().toPerson("friend.remove", f.uuid()));
			y += 30;
		}
		for (PhoneClient.Friend f : phone().friends) {
			PeerView.face(g, f.uuid(), left + 12, y + 2, 16);
			Draw.text(g, Draw.fit(f.name(), 66), left + 33, y + 1, f.online() ? t.text() : t.muted());
			int unread = phone().unread.getOrDefault(f.uuid(), 0);
			String line = unread > 0 ? unread + " new" : f.online() ? f.status() : "Offline";
			Draw.text(g, Draw.fit(line, 66), left + 33, y + 11, unread > 0 ? t.accent() : t.muted());
			if (f.online()) {
				small(g, t, "Call", left + W - 40, y + 3, true, () -> callFriend(f.uuid()));
			}
			taps.add(new Tap(left + 8, y, W - 52, 22, () -> openChat(f.uuid())));
			y += 30;
		}
		g.disableScissor();
		if (phone().friends.isEmpty() && phone().requests.isEmpty()) {
			String text = phone().online() ? "Tap + and type a friend's Minecraft name." : phone().state();
			Draw.wrap(g, text, left + 14, top + 44, W - 28, t.muted());
		}
		// Rows hidden under the header or the typing bar must not take clicks.
		int low = top + 34;
		taps.removeIf(tap -> tap != add && (tap.y < low - 12 || tap.y + 6 > bottom) && tap.y > top + 16);
		if (adding) {
			typing(g, t, "Their Minecraft name", "Add");
		}
	}

	private void callFriend(UUID uuid) {
		phone().toPerson("call.start", uuid);
		page = Page.CALL;
		waitForCall = 40;
	}

	private int waitForCall;

	private void openChat(UUID uuid) {
		chatWith = uuid;
		phone().unread.remove(uuid);
		input.set("");
		show(Page.CHAT);
	}

	private void chat(GuiGraphicsExtractor g, Theme t) {
		header(g, t, phone().name(chatWith));
		phone().unread.remove(chatWith);
		UUID who = chatWith;
		boolean online = phone().friends.stream().anyMatch(f -> f.uuid().equals(who) && f.online());
		if (online) {
			small(g, t, "Call", left + W - 40, top + 14, true, () -> callFriend(who));
		}
		int bottom = top + height0 - 34;
		int y = bottom + (int) scroll;
		g.enableScissor(left, top + 34, left + W, bottom);
		List<PhoneClient.Text> texts = phone().chats.getOrDefault(chatWith, List.of());
		for (PhoneClient.Text text : texts.reversed()) {
			var lines = Draw.lines((text.text()), W - 50);
			int w = lines.stream().mapToInt(font::width).max().orElse(0) + 12;
			int h = lines.size() * 10 + 6;
			y -= h + 6;
			int x = text.mine() ? left + W - 10 - w : left + 10;
			Draw.round(g, x, y, w, h, 7, text.mine() ? t.accent() : t.deep());
			for (int i = 0; i < lines.size(); i++) {
				Draw.text(g, lines.get(i), x + 6, y + 4 + i * 10, text.mine() ? t.onAccent() : t.text());
			}
			if (y < top) {
				break;
			}
		}
		g.disableScissor();
		typing(g, t, "Say something", "Send");
	}

	private void setup(GuiGraphicsExtractor g, Theme t) {
		header(g, t, "Call server");
		Draw.wrap(g, "Phones find each other through a call server. Everyone who wants to talk needs the same address.", left + 14, top + 36, W - 28, t.muted());
		Draw.wrap(g, phone().state(), left + 14, top + 100, W - 28, t.text());
		typing(g, t, "wss://...", "Save");
	}

	private void openSetup() {
		input.set(FlowClient.CONFIG.relay);
		show(Page.SETUP);
	}

	private void typing(GuiGraphicsExtractor g, Theme t, String hint, String button) {
		int y = top + height0 - 30;
		input.draw(g, t, left + 8, y, W - 50, 17, hint, true);
		small(g, t, button, left + W - 38, y + 1, true, this::submit);
	}

	private void submit() {
		String value = input.text().strip();
		switch (page) {
			case CHAT -> phone().text(chatWith, value);
			case FRIENDS -> {
				phone().addFriend(value);
				adding = false;
				show(Page.FRIENDS);
			}
			case SETUP -> {
				FlowClient.CONFIG.relay = value;
				FlowClient.CONFIG.save();
				phone().reconnect();
				return;
			}
			default -> { }
		}
		input.set("");
		scroll = 0;
	}

	private void small(GuiGraphicsExtractor g, Theme t, String label, int x, int y, boolean strong, Runnable action) {
		Tap tap = new Tap(x, y, Draw.width(label) + 10, 15, action);
		boolean hot = tap.has(mx, my);
		Draw.button(g, x, y, tap.w, 16, strong ? t.accent() : t.key(), hot);
		Draw.text(g, label, x + 5, y + 3, strong ? t.onAccent() : t.text());
		taps.add(tap);
	}

	// ---- calls ----

	private void ringing(GuiGraphicsExtractor g, Theme t) {
		PhoneClient.Incoming in = phone().incoming();
		double beat = System.currentTimeMillis() % 1600 / 1600.0;
		int cy = top + height0 / 3;
		int size = 44;
		int ring = (int) (beat * 26);
		Draw.round(g, left + W / 2 - size / 2 - ring, cy - size / 2 - ring, size + ring * 2, size + ring * 2, 40,
			Draw.alpha(t.accent(), (float) (0.4 * (1 - beat))));
		PeerView.face(g, in.uuid(), left + W / 2 - size / 2, cy - size / 2, size);
		Draw.center(g, in.name(), left + W / 2, cy + 40, t.text());
		Draw.center(g, "is calling", left + W / 2, cy + 52, t.muted());
		int y = top + height0 - 46;
		control(g, left + 36, y, Icon.HANG_UP, 0xFFD8453B, 0xFFFFFFFF, "No", phone()::decline);
		control(g, left + W - 36, y, Icon.ANSWER, 0xFF3FA45B, 0xFFFFFFFF, "Yes", () -> {
			phone().accept();
			page = Page.CALL;
			waitForCall = 40;
		});
	}

	private void call(GuiGraphicsExtractor g, Theme t) {
		List<PeerView> peers = phone().peers();
		int x = left + 3;
		int y = top + 3;
		int w = W - 6;
		int h = height0 - 6;
		if (peers.isEmpty()) {
			Draw.center(g, phone().ringing().isEmpty() ? "Connecting..." : "Calling " + phone().ringing().getFirst(), left + W / 2,
				top + height0 / 3, t.text());
		} else {
			int each = h / peers.size();
			for (int i = 0; i < peers.size(); i++) {
				PeerView p = peers.get(i);
				p.draw(g, x, y + i * each, w, each - (i < peers.size() - 1 ? 2 : 0), phone().voice().level(p.uuid));
				String label = p.name + (p.micOff() ? " (mic off)" : "");
				Draw.text(g, label, x + 8, y + i * each + 7, 0xFFFFFFFF);
			}
			Draw.text(g, phone().callTime(), x + 8, y + 18, 0xFFE8E8E8);
		}
		// Our own corner: our skin, or a note that friends can see our view.
		g.nextStratum();
		int sw = 38;
		int sh = 50;
		int sx = x + w - sw - 5;
		int sy = y + 5;
		if (phone().sharing()) {
			Draw.round(g, sx, sy, sw, sh, 5, t.accent());
			Draw.wrap(g, minecraft.level == null ? "Join a world to share" : "They see your view", sx + 4, sy + 6, sw - 6, t.onAccent());
		} else {
			if (self == null) {
				self = new PeerView(minecraft.getUser().getProfileId(), "You");
			}
			LocalPlayer p = minecraft.player;
			self.poseLocal(p == null ? 0 : p.getYHeadRot() - p.yBodyRot, p == null ? 0 : p.getXRot());
			g.fill(sx - 1, sy - 1, sx + sw + 1, sy + sh + 1, t.text());
			self.draw(g, sx, sy, sw, sh, phone().voice().myLevel());
		}
		g.nextStratum();
		if (!phone().voice().problem().isEmpty()) {
			Draw.center(g, phone().voice().problem(), left + W / 2, top + height0 - 66, 0xFFFFC2B8);
		}
		int by = top + height0 - 40;
		control(g, left + 28, by, phone().muted() ? Icon.MIC_OFF : Icon.MIC, phone().muted() ? 0xFFFFFFFF : 0xFF2B2B33,
			phone().muted() ? 0xFF101010 : 0xFFFFFFFF, phone().muted() ? "Unmute" : "Mute", phone()::toggleMute);
		control(g, left + W / 2, by, Icon.HANG_UP, 0xFFD8453B, 0xFFFFFFFF, "End", phone()::hangUp);
		control(g, left + W - 28, by, Icon.FLIP, phone().sharing() ? 0xFFFFFFFF : 0xFF2B2B33,
			phone().sharing() ? 0xFF101010 : 0xFFFFFFFF, "Flip", phone()::flipCamera);
	}

	private void control(GuiGraphicsExtractor g, int cx, int y, Icon mark, int color, int ink, String label, Runnable action) {
		Tap tap = new Tap(cx - 17, y - 3, 34, 36, action);
		Draw.button(g, cx - 17, y - 3, 34, 25, color, tap.has(mx, my));
		Draw.icon(g, mark, cx, y + 9, 15, ink);
		Draw.text(g, label, cx - Draw.width(label) / 2, y + 24, 0xFFFFFFFF);
		taps.add(tap);
	}

	// ---- input ----

	@Override
	public void tick() {
		if (page == Page.SNAKE && phone().incoming() == null) {
			SNAKE.tick();
		}
		if (waitForCall > 0) {
			waitForCall--;
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		for (int i = taps.size() - 1; i >= 0; i--) {
			if (taps.get(i).has(event.x(), event.y())) {
				Tap tap = taps.get(i);
				tap.action.run();
				return true;
			}
		}
		if (minecraft.level == null && (event.x() < left || event.x() > left + W)) {
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		scroll = Math.clamp(scroll + (page == Page.CHAT ? scrollY : -scrollY) * 12, 0, 2000);
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (page == Page.SNAKE && SNAKE.key(event.key())) {
			return true;
		}
		if (writing && input.key(event)) {
			return true;
		}
		if (!writing && FlowClient.phoneKey.matches(event)) {
			onClose();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		return writing ? input.typed(event) : super.charTyped(event);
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
