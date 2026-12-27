package dev.flowza.flow.ui;

import dev.flowza.flow.FlowClient;
import dev.flowza.flow.cosmetics.ShopScreen;
import dev.flowza.flow.cosmetics.Wardrobe;
import dev.flowza.flow.hud.HudEditorScreen;
import dev.flowza.flow.rec.RecordPage;
import dev.flowza.flow.social.Quests;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

/** Where everything about Flow is found and customized in game. */
public final class FlowMenuScreen extends FlowScreen {
	private static final int BAR = 28;
	private static String open = "Mods";
	private final List<Page> pages = new ArrayList<>(List.of(new ModsPage(), new TodayPage(), new FriendsPage(), new RecordPage(), new WaypointsPage(), new VisionPage(), new BoostPage(), new LookPage(), new PhonePage(), new AdminPage()));

	public FlowMenuScreen(Screen parent) {
		super("Flow menu", parent);
	}

	public static FlowMenuScreen at(Screen parent, String page) {
		open = page;
		return new FlowMenuScreen(parent);
	}

	@Override
	protected void draw(GuiGraphicsExtractor g) {
		int w = Math.min(560, width - 20);
		int h = Math.min(360, height - 16);
		int x = (width - w) / 2;
		int y = (height - h) / 2;
		int side = Math.clamp(w * 21 / 100, 88, 108);
		Draw.panel(g, x, y, w, h, t.panel(), t.key());
		g.fill(x + 1, y + 1, x + w - 1, y + BAR, t.deep());
		g.fill(x + 1, y + BAR, x + side, y + h - 1, t.deep());
		g.fill(x + 1, y + BAR, x + w - 1, y + BAR + 1, t.key());
		g.fill(x + side, y + BAR, x + side + 1, y + h - 1, t.key());
		Draw.logo(g, x + 10, y + 7, 16, 0xFFFFFFFF == Theme.on(t.deep()) ? 0xFFFFFFFF : t.text(), t.accent());

		List<Page> shown = pages.stream().filter(Page::shown).toList();
		Page page = shown.stream().filter(p -> p.name.equals(open)).findFirst().orElse(shown.getFirst());
		int row = Math.min(25, (h - BAR - 40) / shown.size());
		for (int i = 0; i < shown.size(); i++) {
			Page p = shown.get(i);
			int py = y + BAR + 7 + i * row;
			boolean on = p == page;
			float warm = warm(x + 1, py, side - 1, row);
			if (on) {
				g.fill(x + 1, py, x + side, py + row, t.key());
				g.fill(x + 1, py, x + 3, py + row, t.accent());
			}
			int ink = on ? t.text() : Draw.mix(t.muted(), t.text(), warm);
			Draw.icon(g, p.icon, x + 15, py + row / 2f, 10, ink);
			Draw.text(g, p.name, x + 28, py + (row - 8) / 2, ink);
			boolean news = p instanceof TodayPage && Quests.waiting() > 0 || p instanceof FriendsPage && FlowClient.phone().requests().size() + FlowClient.phone().trades().size() > 0;
			if (news && !on) {
				g.fill(x + side - 9, py + row / 2 - 2, x + side - 5, py + row / 2 + 2, 0xFFFF4D5E);
			}
			spot(x + 1, py, side - 1, row, () -> {
				open = p.name;
				toTop();
			});
		}
		button(g, x + 8, y + h - 26, side - 15, 18, "Edit HUD", Kind.ACCENT, () -> minecraft.gui.setScreen(new HudEditorScreen(this)));

		button(g, x + w - 24, y + 6, 17, 17, Icon.CLOSE, "", Kind.GHOST, this::onClose);
		String coins = String.format(Locale.ENGLISH, "%,d", Wardrobe.coins());
		int cw = Draw.width(coins) + 24;
		int cx = x + w - 34 - cw;
		Draw.button(g, cx, y + 6, cw, 16, t.raised(), over(cx, y + 6, cw, 16));
		Draw.coin(g, cx + 5, y + 9, 1);
		Draw.text(g, coins, cx + 18, y + 10, t.text());
		spot(cx, y + 6, cw, 16, () -> minecraft.gui.setScreen(new ShopScreen(this)));
		String said = FlowClient.phone().notice();
		Draw.text(g, Draw.fit(said.isEmpty() ? page.name : said, cx - x - side - 24), x + side + 14, y + 10, t.text());

		int px = x + side + 14;
		int pw = w - side - 32;
		beginScroll(g, px, y + BAR + 1, pw, h - BAR - 2);
		int from = y + BAR + 14 - scrolled();
		int end = page.draw(this, g, px, from, pw);
		endScroll(g, end - from + 22);
	}
	@Override
	public void onClose() {
		FlowClient.CONFIG.save();
		super.onClose();
	}
}
