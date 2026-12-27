package dev.flowza.flow.hud;

import dev.flowza.flow.FlowClient;
import dev.flowza.flow.FlowConfig;
import dev.flowza.flow.phone.PeerView;
import dev.flowza.flow.mixin.ToastManagerAccessor;
import dev.flowza.flow.phone.PhoneClient;
import dev.flowza.flow.rec.Recorder;
import dev.flowza.flow.phone.PhoneScreen;
import dev.flowza.flow.ui.Boost;
import dev.flowza.flow.ui.Draw;
import dev.flowza.flow.ui.Icon;
import dev.flowza.flow.social.Spots;
import dev.flowza.flow.ui.Theme;
import dev.flowza.flow.world.Minimap;
import dev.flowza.flow.world.Waypoints;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.util.Util;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** The movable pieces drawn over the game. */
public final class FlowHud {
	/** One movable piece. Drawn at its own origin; placement and scale come from the config. */
	public abstract static class Piece {
		public final String id;
		public final String name;

		Piece(String id, String name) {
			this.id = id;
			this.name = name;
		}

		public abstract int width(Minecraft mc);

		public abstract int height(Minecraft mc);

		abstract void draw(GuiGraphicsExtractor g, Minecraft mc, Theme t, FlowConfig.Hud s);

		boolean visible(Minecraft mc) {
			return true;
		}

		public FlowConfig.Hud settings() {
			return FlowClient.CONFIG.hud.get(id);
		}

		public int x(Minecraft mc) {
			return Math.round(settings().x * (mc.getWindow().getGuiScaledWidth() - width(mc) * settings().scale));
		}

		public int y(Minecraft mc) {
			return Math.round(settings().y * (mc.getWindow().getGuiScaledHeight() - height(mc) * settings().scale));
		}
	}

	private static final class Text extends Piece {
		private final Function<Minecraft, String> value;

		Text(String id, String name, Function<Minecraft, String> value) {
			super(id, name);
			this.value = value;
		}

		@Override
		public int width(Minecraft mc) {
			return Math.max(48, Draw.width(value.apply(mc)) + 10);
		}

		@Override
		public int height(Minecraft mc) {
			return 15;
		}

		@Override
		void draw(GuiGraphicsExtractor g, Minecraft mc, Theme t, FlowConfig.Hud s) {
			int w = width(mc);
			g.fill(0, 0, w, 15, back(s));
			Draw.center(g, value.apply(mc), w / 2, 4, ink(s));
		}
	}

	public static final List<Piece> PIECES = new ArrayList<>();
	private static final long STARTED = Util.getMillis();
	private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH);

	private FlowHud() {
	}

	public static void setup() {
		add(new Text("fps", "FPS", mc -> mc.getFps() + " FPS"), false, 0.006f, 0.012f);
		add(new Text("ping", "Ping", mc -> ping(mc) + " ms"), false, 0.006f, 0.087f);
		add(new Text("cps", "CPS", mc -> Clicks.left() + " | " + Clicks.right() + " CPS"), false, 0.006f, 0.162f);
		add(new Text("coords", "Coordinates", mc -> mc.player == null ? "X: 0  Y: 64  Z: 0"
			: "X: " + mc.player.getBlockX() + "  Y: " + mc.player.getBlockY() + "  Z: " + mc.player.getBlockZ()), false, 0.006f, 0.237f);
		add(new Text("facing", "Direction", mc -> "Facing: " + title(mc.player == null ? "north" : mc.player.getDirection().getName())), false, 0.006f, 0.312f);
		add(new Text("biome", "Biome", mc -> "Biome: " + title(biome(mc))), false, 0.006f, 0.387f);
		add(new Text("speed", "Speed", mc -> String.format(Locale.ENGLISH, "%.1f m/s", mc.player == null ? 0 : Math.hypot(mc.player.getX() - mc.player.xo, mc.player.getZ() - mc.player.zo) * 20)), false, 0.006f, 0.462f);
		add(new Text("day", "Day", mc -> "Day " + (mc.level == null ? 1 : mc.level.getOverworldClockTime() / 24000 + 1)), false, 0.006f, 0.537f);
		add(new Text("clock", "Clock", mc -> LocalTime.now().format(CLOCK)), false, 0.26f, 0.012f);
		add(new Text("memory", "Memory", mc -> {
			Runtime r = Runtime.getRuntime();
			return "Mem: " + (r.totalMemory() - r.freeMemory()) * 100 / r.maxMemory() + "%";
		}), false, 0.26f, 0.087f);
		add(new Text("server", "Server address", mc -> mc.getCurrentServer() == null ? "Singleplayer" : mc.getCurrentServer().ip), false, 0.26f, 0.162f);
		add(new Text("played", "Time played", mc -> {
			long minutes = (Util.getMillis() - STARTED) / 60_000;
			return "Played: " + (minutes < 60 ? minutes + "m" : minutes / 60 + "h " + minutes % 60 + "m");
		}), false, 0.26f, 0.237f);
		add(new Text("saturation", "Saturation", mc -> String.format(Locale.ENGLISH, "Saturation: %.1f", mc.player == null ? 5f : mc.player.getFoodData().getSaturationLevel())), false, 0.26f, 0.312f);
		add(new Potions(), false, 0.006f, 0.72f);
		add(new Map(), false, 0.982f, 0.06f);
		add(new Keystrokes(), false, 0.982f, 0.92f);
		add(new Armor(), false, 0.74f, 0.995f);
		add(new Dot(), true, 0.5f, 0.012f);
		add(new CallWindow(), true, 0.982f, 0.58f);
	}

	/** Every word with a capital, the way Minecraft writes names. */
	private static String title(String words) {
		StringBuilder out = new StringBuilder(words);
		for (int i = 0; i < out.length(); i++) {
			if (i == 0 || out.charAt(i - 1) == ' ') {
				out.setCharAt(i, Character.toUpperCase(out.charAt(i)));
			}
		}
		return out.toString();
	}

	private static String biome(Minecraft mc) {
		return mc.level == null || mc.player == null ? "plains"
			: mc.level.getBiome(mc.player.blockPosition()).unwrapKey().map(k -> k.identifier().getPath().replace('_', ' ')).orElse("unknown");
	}

	/** Puts every piece back where it started. */
	static void reset() {
		FlowClient.CONFIG.hud.clear();
		PIECES.clear();
		setup();
	}

	/** The color a piece writes in. */
	static int ink(FlowConfig.Hud s) {
		return s.color == 0 ? 0xFFFFFFFF : 0xFF000000 | s.color;
	}

	/** The see-through black behind a piece. */
	private static int back(FlowConfig.Hud s) {
		return Draw.alpha(0xFF000000, s.see);
	}

	private static void add(Piece piece, boolean on, float x, float y) {
		PIECES.add(piece);
		FlowConfig.Hud kept = FlowClient.CONFIG.hud.get(piece.id);
		if (kept == null || kept.x < 0) {
			FlowClient.CONFIG.hud.put(piece.id, new FlowConfig.Hud(kept == null ? on : kept.on, x, y));
		}
	}

	static int ping(Minecraft mc) {
		if (mc.player == null || mc.getConnection() == null) {
			return 0;
		}
		PlayerInfo info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
		return info == null ? 0 : info.getLatency();
	}

	public static void draw(GuiGraphicsExtractor g) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.gui.hud.isHidden() || mc.gui.screen() instanceof HudEditorScreen) {
			return;
		}
		Waypoints.draw(g, mc);
		for (Piece piece : PIECES) {
			if (piece.settings().on && piece.visible(mc)) {
				draw(g, mc, piece);
			}
		}
		Spots.draw(g, mc);
		banner(g, mc);
		toast(g, mc);
		Boost.draw(g);
		Recorder.draw(g);
	}

	static void draw(GuiGraphicsExtractor g, Minecraft mc, Piece piece) {
		FlowConfig.Hud s = piece.settings();
		g.pose().pushMatrix();
		int x = piece.x(mc);
		int y = piece.y(mc);
		// Makes room for the game's own messages in the top right corner.
		int toasts = ((ToastManagerAccessor) mc.gui.toastManager()).getOccupiedSlots().length() * 32;
		if (toasts > 0 && y < 5 * 32 && x + piece.width(mc) * s.scale > g.guiWidth() - 160 && x > g.guiWidth() / 2) {
			y += toasts;
		}
		g.pose().translate(x, y);
		g.pose().scale(s.scale, s.scale);
		piece.draw(g, mc, Theme.get(), s);
		g.pose().popMatrix();
	}

	/** Incoming call, shown while playing. */
	private static void banner(GuiGraphicsExtractor g, Minecraft mc) {
		PhoneClient phone = FlowClient.phone();
		if (phone == null || phone.incoming() == null || mc.gui.screen() instanceof PhoneScreen) {
			return;
		}
		Theme t = Theme.get();
		String title = phone.incoming().name() + " is calling";
		String hint = FlowClient.answerKey.getTranslatedKeyMessage().getString() + " to answer";
		int w = Math.max(Draw.width(title), Draw.width(hint)) + 46;
		int x = (g.guiWidth() - w) / 2;
		Draw.panel(g, x, 8, w, 34, t.panel(), t.key());
		PeerView.face(g, phone.incoming().uuid(), x + 8, 15, 20);
		Draw.text(g, title, x + 34, 14, t.text());
		Draw.text(g, hint, x + 34, 26, 0xFF7BD88F);
	}

	/** Notes from friends, quests and the owner, while no Flow screen is open to show them. */
	private static void toast(GuiGraphicsExtractor g, Minecraft mc) {
		PhoneClient phone = FlowClient.phone();
		if (phone == null || mc.gui.screen() != null) {
			return;
		}
		Theme t = Theme.get();
		int y = phone.incoming() == null ? 8 : 48;
		if (!phone.announcement().isEmpty()) {
			var lines = Draw.lines(phone.announcement(), 220);
			int w = Math.max(60, lines.stream().mapToInt(mc.font::width).max().orElse(0)) + 34;
			int h = lines.size() * 11 + 10;
			int x = (g.guiWidth() - w) / 2;
			Draw.panel(g, x, y, w, h, t.accent(), Draw.mix(t.accent(), 0xFFFFFFFF, 0.25f));
			Draw.icon(g, Icon.NEWS, x + 14, y + h / 2f, 14, t.onAccent());
			for (int i = 0; i < lines.size(); i++) {
				Draw.text(g, lines.get(i), x + 26, y + 6 + i * 11, t.onAccent());
			}
			y += h + 5;
		}
		if (!phone.notice().isEmpty()) {
			String text = Draw.fit(phone.notice(), g.guiWidth() - 40);
			int w = Draw.width(text) + 20;
			int x = (g.guiWidth() - w) / 2;
			Draw.panel(g, x, y, w, 19, t.panel(), t.key());
			Draw.text(g, text, x + 10, y + 6, t.text());
		}
	}

	/** Shows that a recording is going on, and for how long. */
	private static final class Dot extends Piece {
		Dot() {
			super("recording", "Recording light");
		}

		@Override
		public int width(Minecraft mc) {
			return 44;
		}

		@Override
		public int height(Minecraft mc) {
			return 15;
		}

		@Override
		boolean visible(Minecraft mc) {
			return Recorder.recording();
		}

		@Override
		void draw(GuiGraphicsExtractor g, Minecraft mc, Theme t, FlowConfig.Hud s) {
			g.fill(0, 0, 44, 15, back(s));
			if (Recorder.paused() || Util.getMillis() / 600 % 2 == 0) {
				g.fill(5, 5, 10, 10, Recorder.paused() ? 0xFFFFC94A : 0xFFFF3B4E);
			}
			long seconds = Recorder.recording() ? (long) Recorder.length() : 0;
			Draw.text(g, String.format("%d:%02d", seconds / 60, seconds % 60), 15, 4, ink(s));
		}
	}

	private static final class Map extends Piece {
		Map() {
			super("minimap", "Minimap");
		}

		@Override
		public int width(Minecraft mc) {
			return Minimap.SIZE;
		}

		@Override
		public int height(Minecraft mc) {
			return Minimap.SIZE + 13;
		}

		@Override
		void draw(GuiGraphicsExtractor g, Minecraft mc, Theme t, FlowConfig.Hud s) {
			Minimap.draw(g, mc);
		}
	}

	/** Active effects with the time that is left. On the right half of the screen it lines up on the right. */
	private static final class Potions extends Piece {
		private static final int ROW = 22;

		Potions() {
			super("potions", "Potion effects");
		}

		private static List<MobEffectInstance> effects(Minecraft mc) {
			List<MobEffectInstance> now = mc.player == null ? List.of() : mc.player.getActiveEffects().stream().sorted().toList();
			return now.isEmpty() && mc.gui.screen() instanceof HudEditorScreen
				? List.of(new MobEffectInstance(MobEffects.SPEED, 1800, 1), new MobEffectInstance(MobEffects.STRENGTH, 900)) : now;
		}

		private static String name(MobEffectInstance e) {
			String level = e.getAmplifier() > 0 && e.getAmplifier() < 10 ? " " + Component.translatable("enchantment.level." + (e.getAmplifier() + 1)).getString() : "";
			return e.getEffect().value().getDisplayName().getString() + level;
		}

		@Override
		public int width(Minecraft mc) {
			return effects(mc).stream().mapToInt(e -> Draw.width(name(e))).max().orElse(60) + 23;
		}

		@Override
		public int height(Minecraft mc) {
			return Math.max(1, effects(mc).size()) * ROW - 2;
		}

		@Override
		boolean visible(Minecraft mc) {
			return !effects(mc).isEmpty();
		}

		@Override
		void draw(GuiGraphicsExtractor g, Minecraft mc, Theme t, FlowConfig.Hud s) {
			boolean right = s.x > 0.5f;
			int w = width(mc);
			int y = 0;
			for (MobEffectInstance e : effects(mc)) {
				g.blitSprite(RenderPipelines.GUI_TEXTURED, Hud.getMobEffectSprite(e.getEffect()), right ? w - 18 : 0, y + 1, 18, 18);
				String name = name(e);
				int seconds = e.getDuration() / 20;
				String left = e.isInfiniteDuration() ? "**:**" : String.format("%d:%02d", seconds / 60, seconds % 60);
				Draw.text(g, name, right ? w - 22 - Draw.width(name) : 22, y + 1, ink(s));
				// The time blinks red when the effect is about to end.
				boolean ending = !e.isInfiniteDuration() && seconds < 10;
				if (!ending || Util.getMillis() / 300 % 2 == 0) {
					Draw.text(g, left, right ? w - 22 - Draw.width(left) : 22, y + 11, ending ? 0xFFFF5555 : 0xFFB4B4B4);
				}
				y += ROW;
			}
		}
	}

	private static final class Keystrokes extends Piece {
		private static final java.util.Map<KeyMapping, Float> LIT = new java.util.HashMap<>();

		Keystrokes() {
			super("keys", "Keystrokes");
		}

		@Override
		public int width(Minecraft mc) {
			return 62;
		}

		@Override
		public int height(Minecraft mc) {
			return 74;
		}

		@Override
		void draw(GuiGraphicsExtractor g, Minecraft mc, Theme t, FlowConfig.Hud s) {
			key(g, s, mc.options.keyUp, "", 21, 0, 20, 20);
			key(g, s, mc.options.keyLeft, "", 0, 21, 20, 20);
			key(g, s, mc.options.keyDown, "", 21, 21, 20, 20);
			key(g, s, mc.options.keyRight, "", 42, 21, 20, 20);
			key(g, s, mc.options.keyAttack, "LMB", 0, 42, 30, 20);
			key(g, s, mc.options.keyUse, "RMB", 31, 42, 31, 20);
			key(g, s, mc.options.keyJump, "-", 0, 63, 62, 11);
		}

		/** Turns white while it is held and fades back, like the keys in PvP videos. */
		private static void key(GuiGraphicsExtractor g, FlowConfig.Hud s, KeyMapping key, String label, int x, int y, int w, int h) {
			float lit = LIT.getOrDefault(key, 0f);
			lit = key.isDown() ? 1 : lit * 0.86f;
			LIT.put(key, lit);
			int back = back(s);
			int see = Math.round((back >>> 24) * (1 - lit) + 190 * lit);
			int gray = Math.round(255 * lit);
			g.fill(x, y, x + w, y + h, see << 24 | gray << 16 | gray << 8 | gray);
			int ink = Draw.mix(ink(s), 0xFF101010, lit);
			if (label.equals("-")) {
				g.fill(x + w / 2 - 10, y + h / 2, x + w / 2 + 10, y + h / 2 + 1, ink);
			} else {
				Draw.center(g, Draw.fit(label.isEmpty() ? key.getTranslatedKeyMessage().getString() : label, w - 2), x + w / 2, y + h / 2 - 4, ink);
			}
		}
	}

	/** What you wear and hold, with how much each thing can still take. */
	private static final class Armor extends Piece {
		private static final EquipmentSlot[] SLOTS = {
			EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.MAINHAND};

		Armor() {
			super("armor", "Armor and tool");
		}

		private static List<ItemStack> worn(Minecraft mc) {
			List<ItemStack> now = mc.player == null ? List.of() : Arrays.stream(SLOTS).map(mc.player::getItemBySlot).filter(i -> !i.isEmpty()).toList();
			return now.isEmpty() && mc.gui.screen() instanceof HudEditorScreen
				? List.of(Draw.stack(Items.DIAMOND_HELMET), Draw.stack(Items.DIAMOND_CHESTPLATE), Draw.stack(Items.DIAMOND_LEGGINGS), Draw.stack(Items.DIAMOND_BOOTS)) : now;
		}

		@Override
		public int width(Minecraft mc) {
			return 42;
		}

		@Override
		public int height(Minecraft mc) {
			return Math.max(1, worn(mc).size()) * 16;
		}

		@Override
		boolean visible(Minecraft mc) {
			return !worn(mc).isEmpty();
		}

		@Override
		void draw(GuiGraphicsExtractor g, Minecraft mc, Theme t, FlowConfig.Hud s) {
			boolean right = s.x > 0.85f;
			int y = 0;
			for (ItemStack stack : worn(mc)) {
				g.item(stack, right ? 26 : 0, y);
				String text = stack.isDamageableItem() ? "" + (stack.getMaxDamage() - stack.getDamageValue()) : stack.getCount() > 1 ? "" + stack.getCount() : "";
				float share = stack.isDamageableItem() ? 1 - stack.getDamageValue() / (float) stack.getMaxDamage() : 1;
				int ink = share > 0.6f ? ink(s) : share > 0.25f ? 0xFFFFD24A : 0xFFFF5555;
				Draw.text(g, text, right ? 23 - Draw.width(text) : 19, y + 4, ink);
				y += 16;
			}
		}
	}

	/** The friend you are calling, kept on screen while you play. */
	private static final class CallWindow extends Piece {
		CallWindow() {
			super("call", "Call window");
		}

		@Override
		public int width(Minecraft mc) {
			return 100;
		}

		@Override
		public int height(Minecraft mc) {
			return 70;
		}

		@Override
		boolean visible(Minecraft mc) {
			PhoneClient phone = FlowClient.phone();
			return phone != null && phone.inCall() && !(mc.gui.screen() instanceof PhoneScreen);
		}

		@Override
		void draw(GuiGraphicsExtractor g, Minecraft mc, Theme t, FlowConfig.Hud s) {
			Draw.panel(g, 0, 0, 100, 70, t.panel(), t.key());
			PhoneClient phone = FlowClient.phone();
			if (phone == null || !phone.inCall()) {
				Draw.center(g, "Calls go here", 50, 31, t.muted());
				return;
			}
			PeerView peer = phone.firstPeer();
			if (peer == null) {
				Draw.center(g, "Ringing...", 50, 24, t.text());
			} else {
				peer.drawSmall(g, 2, 2, 96, 54);
			}
			String state = phone.muted() ? "mic off" : "mic on";
			if (phone.sharing()) {
				state += ", sharing";
			}
			Draw.text(g, Draw.fit(state, 92), 5, 59, phone.sharing() ? t.accent() : t.muted());
		}
	}
}
