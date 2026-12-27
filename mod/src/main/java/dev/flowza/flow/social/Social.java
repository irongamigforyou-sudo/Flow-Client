package dev.flowza.flow.social;

import dev.flowza.flow.FlowClient;
import net.minecraft.client.Minecraft;

/** Everything you do with other people. */
public final class Social {
	private Social() {
	}

	public static void tick(Minecraft mc) {
		Emotes.tick(mc);
		Quests.tick(mc);
		while (FlowClient.emoteKey.consumeClick()) {
			if (mc.player != null) {
				mc.gui.setScreen(new EmoteScreen());
			}
		}
		while (FlowClient.pointKey.consumeClick()) {
			if (mc.player != null) {
				Spots.point(mc);
			}
		}
	}
}
