package dev.flowza.flow.ui;

import dev.flowza.flow.cosmetics.Wardrobe;
import dev.flowza.flow.phone.PeerView;
import dev.flowza.flow.social.Quests;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;

/** The corner of the title screen: Flow's logo floating on moving water, with you, your coins and today's quests beside it. */
final class CornerPlate extends FlowButton {
	static final int H = 42;
	/** Where the logo's part ends. */
	private static final int WATER = 82;
	private float warm;
	private long last;

	CornerPlate(Minecraft mc, Screen parent) {
		super(0, 0, WATER + 41 + Math.max(Draw.width(mc.getUser().getName()), 58), H, null, false, Component.literal("Today"), () -> mc.gui.setScreen(FlowMenuScreen.at(parent, "Today")));
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
		Theme t = Theme.get();
		long now = Util.getMillis();
		warm += ((isHoveredOrFocused() ? 1 : 0) - warm) * Math.min(1, (now - last) / 70f);
		last = now;
		int face = Draw.hot(t.raised(), warm);
		int ink = Theme.on(face);
		int bottom = H - 2;
		g.fill(0, 0, width + 1, H + 1, 0xFF000000);
		g.fill(0, 0, width, H, face);
		// The water rises a little when you point at it.
		int depth = 20 + Math.round(6 * warm);
		Draw.waves(g, 0, bottom, WATER, depth, Draw.mix(face, t.accent(), 0.3f), Draw.mix(face, t.accent(), 0.6f));
		float bob = (float) Math.sin(now / 900.0) * 1.3f;
		Draw.logo(g, 11, 8 + bob, 24, ink, t.accent());
		g.fill(WATER, 0, WATER + 1, bottom, 0xFF000000);
		// The same colored edge as the tabs on the other side.
		g.fill(0, bottom, width, H, t.accent());

		Minecraft mc = Minecraft.getInstance();
		int x = WATER + 10;
		g.fill(x - 1, 10, x + 21, 32, 0xFF000000);
		PeerView.face(g, mc.getUser().getProfileId(), x, 11, 20);
		x += 27;
		Draw.text(g, mc.getUser().getName(), x, 11, ink);
		int waiting = Quests.waiting();
		if (waiting > 0) {
			Draw.text(g, waiting == 1 ? "1 reward" : waiting + " rewards", x, 23, t.second());
		} else {
			Draw.coin(g, x, 22, 1);
			Draw.text(g, String.format(Locale.ENGLISH, "%,d", Wardrobe.coins()), x + 13, 23, Draw.mix(face, ink, 0.75f));
		}
	}
}
