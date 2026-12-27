package dev.flowza.flow.world;

import dev.flowza.flow.FlowClient;
import net.minecraft.client.Minecraft;

/** Keeps everything that follows the world up to date. */
public final class World {
	private World() {
	}

	public static void tick(Minecraft mc) {
		Vision.tick(mc);
		Waypoints.tick(mc);
		Minimap.tick(mc);
		while (FlowClient.waypointKey.consumeClick()) {
			if (mc.player != null) {
				Waypoints.add("");
			}
		}
		while (FlowClient.mapKey.consumeClick()) {
			FlowClient.CONFIG.hud.get("minimap").on ^= true;
		}
	}
}
