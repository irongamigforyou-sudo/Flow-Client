package dev.flowza.flow.ui;

import dev.flowza.flow.FlowClient;
import dev.flowza.flow.FlowConfig;
import dev.flowza.flow.world.Waypoint;
import dev.flowza.flow.world.Waypoints;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

final class WaypointsPage extends Page {
	private final Field name = new Field(28, this::add);

	WaypointsPage() {
		super("Map", Icon.PIN);
	}

	private void add(String text) {
		if (Minecraft.getInstance().player != null) {
			Waypoints.add(text);
			name.set("");
		}
	}

	@Override
	public int draw(FlowScreen s, GuiGraphicsExtractor g, int x, int y, int w) {
		FlowConfig c = FlowClient.CONFIG;
		Minecraft mc = Minecraft.getInstance();
		FlowConfig.Hud map = c.hud.get("minimap");
		int half = (w - 8) / 2;
		s.toggle(g, x, y, half, "Minimap (" + FlowClient.mapKey.getTranslatedKeyMessage().getString() + ")", () -> map.on, () -> map.on = !map.on);
		y = s.toggle(g, x + half + 8, y, half, "Turns with me", () -> c.mapTurns, () -> c.mapTurns = !c.mapTurns);
		s.choice(g, x, y, half, "Shape", new String[] {"Round", "Square"}, c.mapRound ? 0 : 1, i -> c.mapRound = i == 0);
		y = s.choice(g, x + half + 8, y, half, "Zoom", new String[] {"3x", "2x", "1x"}, c.mapReach - 1, i -> c.mapReach = i + 1);
		s.toggle(g, x, y, half, "Show waypoints", () -> c.waypoints, () -> c.waypoints = !c.waypoints);
		y = s.toggle(g, x + half + 8, y, half, "Mark my deaths", () -> c.deathMarker, () -> c.deathMarker = !c.deathMarker);
		y = s.heading(g, x, y + 2, "Waypoints");
		if (mc.player == null) {
			return s.note(g, x, y, w, "Join a world to see the waypoints you made there.");
		}
		s.field(g, name, x, y, w - 86, 20, "Name this spot");
		s.button(g, x + w - 80, y, 80, 20, Icon.PLUS, "Add here", FlowScreen.Kind.ACCENT, () -> add(name.text()));
		y += 29;
		List<Waypoint> here = List.copyOf(Waypoints.here());
		if (here.isEmpty()) {
			return s.note(g, x, y, w, "None yet. While playing, press " + FlowClient.waypointKey.getTranslatedKeyMessage().getString() + " to mark where you stand.");
		}
		for (Waypoint p : here) {
			Draw.round(g, x, y, w, 26, 7, s.t.raised());
			Draw.block(g, x + 15, y + 13, 13, 0xFF000000 | p.color);
			s.spot(x + 4, y + 2, 22, 22, () -> {
				int next = 0;
				for (int i = 0; i < Waypoints.COLORS.length; i++) {
					next = Waypoints.COLORS[i] == p.color ? (i + 1) % Waypoints.COLORS.length : next;
				}
				p.color = Waypoints.COLORS[next];
				Waypoints.save();
			});
			Draw.text(g, Draw.fit(p.name, w - 190), x + 29, y + 9, s.t.text());
			String place = p.x + " " + p.y + " " + p.z + (p.dimension.equals(Waypoints.dimension(mc)) ? "" : ", " + p.dimension.replaceAll(".*:(the_)?", ""));
			Draw.text(g, place, x + w - 60 - Draw.width(place), y + 9, s.t.muted());
			s.button(g, x + w - 52, y + 4, 22, 18, p.on ? Icon.EYE : Icon.DOT, "", p.on ? FlowScreen.Kind.QUIET : FlowScreen.Kind.GHOST, () -> {
				p.on = !p.on;
				Waypoints.save();
			});
			s.button(g, x + w - 27, y + 4, 22, 18, Icon.TRASH, "", FlowScreen.Kind.GHOST, () -> Waypoints.remove(p));
			y += 34;
		}
		return y;
	}
}
