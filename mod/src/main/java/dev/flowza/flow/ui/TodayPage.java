package dev.flowza.flow.ui;

import dev.flowza.flow.FlowClient;
import dev.flowza.flow.cosmetics.ShopScreen;
import dev.flowza.flow.cosmetics.Wardrobe;
import dev.flowza.flow.social.Board;
import dev.flowza.flow.social.Quests;
import dev.flowza.shared.Daily;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** The daily quests and the news. */
final class TodayPage extends Page {
	private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH);

	TodayPage() {
		super("Today", Icon.QUESTS);
	}

	@Override
	public int draw(FlowScreen s, GuiGraphicsExtractor g, int x, int y, int w) {
		Theme t = s.t;
		Draw.round(g, x, y, w, 30, 8, t.raised());
		Draw.coin(g, x + 10, y + 10, 1);
		Draw.big(g, String.format(Locale.ENGLISH, "%,d", Wardrobe.coins()), x + 26, y + 11, 1, t.text());
		s.button(g, x + w - 76, y + 5, 70, 20, Icon.BAG, "Shop", FlowScreen.Kind.ACCENT, () -> Minecraft.getInstance().gui.setScreen(new ShopScreen(s)));
		y += 40;
		long minutes = Duration.between(Instant.now(), Daily.today().plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant()).toMinutes();
		String left = "New ones in " + (minutes < 60 ? minutes + " min" : minutes / 60 + " h");
		Draw.text(g, left, x + w - Draw.width(left), y + 6, t.muted());
		y = s.heading(g, x, y, "Daily quests");
		for (Daily.Quest q : Quests.today()) {
			int done = Quests.progress(q);
			boolean claimed = Quests.claimed(q);
			boolean ready = done >= q.goal() && !claimed;
			Draw.round(g, x, y, w, 34, 7, t.raised());
			Draw.text(g, Draw.fit(q.text(), w - 100), x + 10, y + 7, claimed ? t.muted() : t.text());
			int bar = w - 106;
			Draw.round(g, x + 10, y + 21, bar, 5, 2, t.deep());
			if (done > 0) {
				Draw.round(g, x + 10, y + 21, Math.max(5, bar * done / q.goal()), 5, 2, claimed ? t.key() : t.second());
			}
			String pay = "+" + Board.market().reward(q.reward(), System.currentTimeMillis());
			if (ready) {
				s.button(g, x + w - 84, y + 7, 76, 20, "Collect " + pay, FlowScreen.Kind.ACCENT, () -> Quests.claim(q));
			} else if (claimed) {
				Draw.icon(g, Icon.CHECK, x + w - 20, y + 17, 13, t.accent());
			} else {
				Draw.coin(g, x + w - 20, y + 6, 1);
				Draw.text(g, pay, x + w - 23 - Draw.width(pay), y + 7, t.text());
				String far = done + " / " + q.goal();
				Draw.text(g, far, x + w - 10 - Draw.width(far), y + 19, t.muted());
			}
			y += 42;
		}
		y = s.note(g, x, y, w, "Collect all three for " + Board.market().reward(Daily.ALL_DONE, System.currentTimeMillis()) + " more coins.");
		y = s.heading(g, x, y + 2, "News");
		if (Board.news().isEmpty()) {
			return s.note(g, x, y, w, FlowClient.phone().online() ? "Nothing new right now." : "News shows up here once Flow's server is reachable.");
		}
		for (Board.News n : Board.news()) {
			int lines = n.text().isEmpty() ? 0 : Draw.lines(n.text(), w - 20).size();
			int h = 22 + lines * 11 + (lines == 0 ? 0 : 4);
			Draw.round(g, x, y, w, h, 7, t.raised());
			String day = DAY.format(Instant.ofEpochMilli(n.time()).atZone(ZoneId.systemDefault()));
			Draw.text(g, Draw.fit(n.title(), w - 30 - Draw.width(day)), x + 10, y + 7, t.text());
			Draw.text(g, day, x + w - 10 - Draw.width(day), y + 7, t.muted());
			if (lines > 0) {
				Draw.wrap(g, n.text(), x + 10, y + 21, w - 20, t.muted());
			}
			y += h + 8;
		}
		return y;
	}
}
