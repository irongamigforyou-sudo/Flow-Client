package dev.flowza.flow.ui;

import dev.flowza.flow.cosmetics.Person;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.LogoRenderer;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.client.gui.screens.CreditsAndAttributionScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.multiplayer.SafetyScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** Flow's title screen: Flow's corner piece at the top left, Minecraft's over one tidy column of buttons, you on the left, and Flow's own tabs on the right edge. */
public final class FlowTitle {
	private static final int GAP = 8;
	private static final int H = 20;
	private static final int SIDE = 92;
	/** How tall Minecraft's logo is, and the space under it. */
	private static final int LOGO = 41;
	private static final float SHRINK = 0.8f;
	private static final int UNDER = 22;
	private static final LogoRenderer MINECRAFT = new LogoRenderer(true);

	/** How far you were dragged around since the title screen opened. */
	private static float turned;
	private static float tilt = Person.LEVEL;

	private FlowTitle() {
	}

	/** Where you stand, and how big. */
	private record Place(int cx, int middle, int reach, float scale) {
		static Place of(int width, int height) {
			// Level with the bottom of the buttons.
			int feet = buttons(width, height) + (H + GAP) * 3 - GAP;
			float scale = Math.min(66, (feet - 20) / 2.3f);
			return new Place(width - beside(width), Math.round(feet - scale * 0.95f), Math.round(scale * 1.35f), scale);
		}
	}

	/** Lets you be dragged around. It draws nothing itself. */
	private static final class Handle extends AbstractWidget {
		Handle(Place p) {
			super(p.cx - p.reach / 2, p.middle - p.reach, p.reach, p.reach * 2, Component.literal("You"));
		}

		@Override
		protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
		}

		@Override
		protected void onDrag(MouseButtonEvent event, double dx, double dy) {
			turned -= (float) dx * 1.6f;
			tilt = Person.tilted(tilt, dy);
		}

		@Override
		protected boolean isValidClickButton(MouseButtonInfo button) {
			return true;
		}

		@Override
		public void playDownSound(SoundManager sounds) {
		}

		@Override
		public ComponentPath nextFocusPath(FocusNavigationEvent event) {
			return null;
		}

		@Override
		protected void updateWidgetNarration(NarrationElementOutput output) {
		}
	}

	private static int column(int width) {
		return Math.clamp(width * 26 / 100, 150, 200);
	}

	/** Whether there is room for you beside the buttons. */
	private static boolean wide(int width) {
		return width >= column(width) + (SIDE + 28) * 2 + 16;
	}

	private static int buttons(int width, int height) {
		// In a short window the middle moves down a little, to stay clear of the corner piece.
		return Math.max(CornerPlate.H + 14, (height - LOGO - UNDER - 3 * (H + GAP)) / 2) + LOGO + UNDER;
	}

	/** The middle of the space beside the center column. */
	private static int beside(int width) {
		int half = column(width) / 2;
		return width / 2 + half + Math.min(120, (width / 2 - half) / 2);
	}

	public static List<AbstractWidget> widgets(Minecraft mc, Screen parent, int width, int height) {
		List<AbstractWidget> list = new ArrayList<>();
		int w = column(width);
		int x = (width - w) / 2;
		int y = buttons(width, height);
		int step = H + GAP;
		list.add(new FlowButton(x, y, w, H, null, true, Component.translatable("menu.singleplayer"), () -> mc.gui.setScreen(new SelectWorldScreen(parent))));
		FlowButton servers = new FlowButton(x, y + step, w, H, null, false, Component.translatable("menu.multiplayer"),
			() -> mc.gui.setScreen(mc.options.skipMultiplayerWarning ? new JoinMultiplayerScreen(parent) : new SafetyScreen(parent)));
		servers.active = mc.allowsMultiplayer();
		list.add(servers);
		int half = (w - GAP) / 2;
		list.add(new FlowButton(x, y + step * 2, half, H, null, false, Component.literal("Options"), () -> mc.gui.setScreen(new OptionsScreen(parent, mc.options))));
		list.add(new FlowButton(x + w - half, y + step * 2, half, H, null, false, Component.literal("Quit"), mc::stop));

		if (wide(width)) {
			turned = 0;
			tilt = Person.LEVEL;
			list.add(new Handle(Place.of(width, height)));
		}
		list.add(new CornerPlate(mc, parent));
		list.addAll(SideTab.all(mc, parent, width, height));
		return list;
	}

	public static void draw(GuiGraphicsExtractor g, int width, int height, int mouseX, int mouseY) {
		Backdrop.draw(g, width, height, mouseX, mouseY);
		g.fill(0, 0, width, height, 0x30000000);
		g.fillGradient(0, height * 2 / 3, width, height, 0, 0x80000000);
		int buttons = buttons(width, height);
		// A little smaller than in the plain game, so it stays clear of the player.
		g.pose().pushMatrix();
		g.pose().translate(width / 2f, buttons - UNDER - LOGO);
		g.pose().scale(SHRINK, SHRINK);
		MINECRAFT.extractRenderState(g, 0, 1, 0);
		g.pose().popMatrix();
		if (wide(width)) {
			Place p = Place.of(width, height);
			// Faces the pointer a little, like somebody looking at what you are doing.
			float turn = 180 + 26 * (p.cx - mouseX) / (float) width + turned;
			Person.draw(g, p.cx - p.reach, p.middle - p.reach, p.cx + p.reach, p.middle + p.reach, p.scale, turn, tilt);
		}
		Draw.text(g, "Minecraft " + SharedConstants.getCurrentVersion().name(), 6, height - 11, 0xFFFFFFFF);
		String credits = "Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft.";
		int room = width - 100;
		List<FormattedCharSequence> lines = Draw.lines(credits, room);
		int y = height - 11 * lines.size();
		for (FormattedCharSequence line : lines) {
			Draw.text(g, line, width - 6 - Minecraft.getInstance().font.width(line), y, 0xFFC9CDD6);
			y += 11;
		}
	}
	public static Screen credits(Screen parent) {
		return new CreditsAndAttributionScreen(parent);
	}
}
