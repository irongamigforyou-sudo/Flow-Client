package dev.flowza.flow.ui;

import dev.flowza.flow.FlowClient;
import dev.flowza.flow.cosmetics.ShopScreen;
import dev.flowza.flow.phone.PhoneScreen;
import dev.flowza.flow.social.Quests;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;

/** A tab on the right edge of the title screen and the pause menu. It slides out and shows its name when pointed at. */
public final class SideTab extends FlowButton {
	private static final int W = 28;
	private static final int H = 26;
	private static final int GAP = 6;
	private final Icon icon;
	private final BooleanSupplier news;
	private float out;
	private long last;

	private SideTab(int x, int y, Icon icon, String label, BooleanSupplier news, Runnable action) {
		super(x, y, W, H, icon, false, Component.literal(label), action);
		this.icon = icon;
		this.news = news;
	}

	public static List<SideTab> all(Minecraft mc, Screen parent, int width, int height) {
		List<SideTab> list = new ArrayList<>();
		int x = width - W;
		int y = (height - 5 * H - 4 * GAP) / 2;
		int step = H + GAP;
		list.add(new SideTab(x, y, Icon.SLIDERS, "Flow menu", () -> Quests.waiting() > 0, () -> mc.gui.setScreen(FlowMenuScreen.at(parent, "Mods"))));
		list.add(new SideTab(x, y + step, Icon.BAG, "Shop", () -> false, () -> mc.gui.setScreen(new ShopScreen(parent))));
		list.add(new SideTab(x, y + step * 2, Icon.PEOPLE, "Friends", () -> FlowClient.phone() != null && FlowClient.phone().requests().size() + FlowClient.phone().trades().size() > 0,
			() -> mc.gui.setScreen(FlowMenuScreen.at(parent, "Friends"))));
		list.add(new SideTab(x, y + step * 3, Icon.PHONE, "Phone", () -> false, () -> mc.gui.setScreen(new PhoneScreen(parent))));
		list.add(new SideTab(x, y + step * 4, Icon.VIDEO, "Recorder", () -> false, () -> mc.gui.setScreen(FlowMenuScreen.at(parent, "Record"))));
		return list;
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
		Theme t = Theme.get();
		long now = Util.getMillis();
		boolean on = isHoveredOrFocused();
		out += ((on ? 1 : 0) - out) * Math.min(1, (now - last) / 60f);
		last = now;
		String label = getMessage().getString();
		int more = Math.round((Draw.width(label) + 8) * out);
		int x = getX() - more;
		int y = getY();
		int right = getX() + W;
		int face = Draw.mix(t.raised(), t.accent(), out);
		int ink = Theme.on(face);
		g.fill(x - 1, y - 1, right, y + H + 1, 0xFF000000);
		Draw.button(g, x, y, right - x, H, face, false);
		// The colored edge that makes it read as a tab.
		g.fill(x, y, x + 2, y + H, t.accent());
		Draw.icon(g, icon, x + 15, y + H / 2f, 10, ink);
		if (more > 8) {
			g.enableScissor(x + 24, y, right, y + H);
			Draw.text(g, label, x + 27, y + (H - 8) / 2, ink);
			g.disableScissor();
		}
		if (news.getAsBoolean()) {
			g.fill(x + 20, y + 4, x + 25, y + 9, 0xFF000000);
			g.fill(x + 21, y + 5, x + 24, y + 8, 0xFFFF4D5E);
		}
	}
}
