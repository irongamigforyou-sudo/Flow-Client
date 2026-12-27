package dev.flowza.calltest;

import dev.flowza.flow.cosmetics.Person;
import dev.flowza.flow.social.Emotes;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Six moments of six emotes at once, to look at in a picture. */
final class DanceSheet extends Screen {
	private final int from;

	DanceSheet(int from) {
		super(Component.literal("Dances"));
		this.from = from;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
		g.fill(0, 0, width, height, 0xFF3A404C);
		Emotes.Emote[] all = Emotes.Emote.values();
		int w = width / 12;
		int h = height / 3;
		for (int i = 0; i < 6; i++) {
			for (int k = 0; k < 6; k++) {
				int x = i % 2 * 6 * w + k * w;
				int y = i / 2 * h;
				Person.emote(g, all[from + i], 0.5f + k * 0.13f, x, y, x + w, y + h, h / 3f);
			}
			g.text(font, all[from + i].title, i % 2 * 6 * w + 4, i / 2 * h + 4, 0xFFFFFFFF);
		}
	}
}
