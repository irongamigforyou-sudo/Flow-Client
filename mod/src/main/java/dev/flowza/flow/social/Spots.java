package dev.flowza.flow.social;

import com.google.gson.JsonObject;
import dev.flowza.flow.FlowClient;
import dev.flowza.flow.ui.Draw;
import dev.flowza.flow.ui.Icon;
import dev.flowza.flow.world.Waypoints;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Util;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Points at a spot for your friends in the same world. Each person has one marker at a time. */
public final class Spots {
	private static final long SHOWN = 12_000;

	private record Spot(String name, Vec3 at, String dimension, boolean danger, long time) {
	}

	private static final List<Spot> SPOTS = new ArrayList<>();

	private Spots() {
	}

	public static void point(Minecraft mc) {
		HitResult hit = mc.player.pick(200, 1, false);
		if (hit.getType() == HitResult.Type.MISS) {
			return;
		}
		Vec3 at = hit.getLocation();
		boolean danger = mc.player.isShiftKeyDown();
		add(new Spot(mc.getUser().getName(), at, Waypoints.dimension(mc), danger, Util.getMillis()));
		FlowClient.phone().send("spot", "x", at.x, "y", at.y, "z", at.z, "dimension", Waypoints.dimension(mc), "danger", danger);
	}

	public static void receive(JsonObject m) {
		add(new Spot(m.get("name").getAsString(), new Vec3(m.get("x").getAsDouble(), m.get("y").getAsDouble(), m.get("z").getAsDouble()),
			m.get("dimension").getAsString(), m.get("danger").getAsBoolean(), Util.getMillis()));
	}

	private static void add(Spot spot) {
		SPOTS.removeIf(s -> s.name.equals(spot.name));
		SPOTS.add(spot);
	}

	public static int shown() {
		return SPOTS.size();
	}

	public static void draw(GuiGraphicsExtractor g, Minecraft mc) {
		long now = Util.getMillis();
		SPOTS.removeIf(s -> now - s.time > SHOWN);
		if (mc.level == null || mc.player == null) {
			SPOTS.clear();
			return;
		}
		for (Spot s : SPOTS) {
			if (s.dimension.equals(Waypoints.dimension(mc))) {
				float fade = Math.min(1, (SHOWN - (now - s.time)) / 800f);
				float[] p = Waypoints.onScreen(mc, s.at, g.guiWidth(), g.guiHeight());
				float grow = (now - s.time) % 1500 / 1500f;
				int color = s.danger ? 0xFF5C5C : 0xFFC95C;
				if (p != null) {
					int size = Math.round(16 + grow * 22);
					g.outline(Math.round(p[0]) - size / 2, Math.round(p[1]) - size / 2, size, size, Draw.alpha(0xFF000000 | color, (1 - grow) * fade));
				}
				Waypoints.marker(g, mc, s.at, s.name + (s.danger ? ": watch out" : ": look here"), color, s.danger ? Icon.CLOSE : Icon.EYE, fade);
			}
		}
	}
}
