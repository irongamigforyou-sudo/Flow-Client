package dev.flowza.flow.ui;

import dev.flowza.flow.FlowClient;
import dev.flowza.flow.FlowConfig;
import dev.flowza.flow.hud.FlowHud;
import dev.flowza.flow.hud.HudEditorScreen;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Everything Flow adds to the game, each on a card that switches it on or off. */
final class ModsPage extends Page {
	private static final String[] KINDS = {"All", "On", "HUD", "World"};
	private static final int CARD = 64;

	private record Mod(String name, ItemStack item, boolean hud, BooleanSupplier on, Runnable flip, Runnable options) {
	}

	private final Field search = new Field(24, text -> { });
	private final List<Mod> mods = new ArrayList<>();
	private int kind;

	ModsPage() {
		super("Mods", Icon.SLIDERS);
	}

	private static Item item(String piece) {
		return switch (piece) {
			case "fps" -> Items.ENDER_EYE;
			case "ping" -> Items.REPEATER;
			case "cps" -> Items.DIAMOND_SWORD;
			case "coords" -> Items.MAP;
			case "facing" -> Items.COMPASS;
			case "clock" -> Items.CLOCK;
			case "memory" -> Items.COMPARATOR;
			case "server" -> Items.NAME_TAG;
			case "biome" -> Items.GRASS_BLOCK;
			case "speed" -> Items.SUGAR;
			case "day" -> Items.SUNFLOWER;
			case "played" -> Items.CAKE;
			case "saturation" -> Items.COOKED_BEEF;
			case "potions" -> Items.BREWING_STAND;
			case "minimap" -> Items.FILLED_MAP;
			case "keys" -> Items.LEVER;
			case "armor" -> Items.DIAMOND_CHESTPLATE;
			case "recording" -> Items.JUKEBOX;
			case "call" -> Items.BELL;
			default -> Items.PAPER;
		};
	}

	private void fill(FlowScreen s) {
		FlowConfig c = FlowClient.CONFIG;
		Minecraft mc = Minecraft.getInstance();
		mods.clear();
		for (FlowHud.Piece p : FlowHud.PIECES) {
			FlowConfig.Hud h = p.settings();
			mods.add(new Mod(p.name, Draw.stack(item(p.id)), true, () -> h.on, () -> h.on = !h.on,
				() -> mc.gui.setScreen(p.id.equals("minimap") ? FlowMenuScreen.at(s.parent, "Map") : new HudEditorScreen(s, p))));
		}
		mods.add(new Mod("Waypoints", Draw.stack(Items.LODESTONE), false, () -> c.waypoints, () -> c.waypoints = !c.waypoints, () -> mc.gui.setScreen(FlowMenuScreen.at(s.parent, "Map"))));
		Runnable vision = () -> mc.gui.setScreen(FlowMenuScreen.at(s.parent, "Vision"));
		mods.add(new Mod("Zoom", Draw.stack(Items.SPYGLASS), false, () -> c.zoom, () -> c.zoom = !c.zoom, vision));
		mods.add(new Mod("Freelook", Draw.stack(Items.ENDER_PEARL), false, () -> c.freelook, () -> c.freelook = !c.freelook, vision));
		mods.add(new Mod("Fullbright", Draw.stack(Items.GLOWSTONE), false, () -> c.fullbright, () -> c.fullbright = !c.fullbright, vision));
	}

	@Override
	public int draw(FlowScreen s, GuiGraphicsExtractor g, int x, int y, int w) {
		if (mods.isEmpty()) {
			fill(s);
		}
		int at = x;
		for (int i = 0; i < KINDS.length; i++) {
			int index = i;
			int each = Draw.width(KINDS[i]) + 14;
			s.button(g, at, y, each, 17, KINDS[i], kind == i ? FlowScreen.Kind.ACCENT : FlowScreen.Kind.QUIET, () -> kind = index);
			at += each + 6;
		}
		s.field(g, search, at + 4, y, x + w - at - 4, 17, "Search");
		y += 27;
		String wanted = search.text().strip().toLowerCase(Locale.ROOT);
		List<Mod> shown = mods.stream().filter(m -> (kind == 0 || kind == 1 && m.on.getAsBoolean() || kind == 2 && m.hud || kind == 3 && !m.hud)
			&& m.name.toLowerCase(Locale.ROOT).contains(wanted)).toList();
		if (shown.isEmpty()) {
			return s.note(g, x, y + 4, w, "Nothing found.");
		}
		int across = Math.max(2, (w + 8) / 92);
		int each = (w - (across - 1) * 8) / across;
		for (int i = 0; i < shown.size(); i++) {
			card(s, g, shown.get(i), x + i % across * (each + 8), y + i / across * (CARD + 8), each);
		}
		return y + (shown.size() + across - 1) / across * (CARD + 8);
	}

	private void card(FlowScreen s, GuiGraphicsExtractor g, Mod m, int x, int y, int w) {
		boolean on = m.on.getAsBoolean();
		Theme t = s.t;
		float warm = s.warm(x, y, w, CARD - 14);
		g.fill(x - 1, y - 1, x + w + 1, y + CARD + 1, 0xFF000000);
		g.fill(x, y, x + w, y + CARD, Draw.mix(t.raised(), t.key(), warm));
		g.item(m.item, x + w / 2 - 8, y + 7);
		Draw.center(g, Draw.fit(m.name, w - 4), x + w / 2, y + 27, on ? t.text() : t.muted());
		Draw.center(g, "Options", x + w / 2, y + 39, Draw.mix(t.muted(), t.text(), warm));
		s.spot(x, y, w, CARD - 14, m.options);
		int face = on ? Theme.ON : Theme.OFF;
		Draw.button(g, x, y + CARD - 14, w, 14, Draw.hot(face, s.warm(x, y + CARD - 14, w, 14)), false);
		Draw.center(g, on ? "ENABLED" : "DISABLED", x + w / 2, y + CARD - 11, 0xFFFFFFFF);
		s.spot(x, y + CARD - 14, w, 14, m.flip);
	}
}
