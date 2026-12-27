package dev.flowza.calltest;

import dev.flowza.flow.social.EmoteScreen;
import dev.flowza.flow.social.Emotes;
import dev.flowza.flow.cosmetics.ShopScreen;
import dev.flowza.flow.phone.PhoneScreen;
import dev.flowza.flow.ui.FlowMenuScreen;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

/** Takes pictures of the title screen and the menus at every size the interface can have. */
final class LookTest {
	private record Step(String name, BooleanSupplier ready, Runnable action, int settle) {
	}

	private static final List<Step> STEPS = new ArrayList<>();
	private static int wait = 40;
	private static int stuck;

	private static Minecraft mc() {
		return Minecraft.getInstance();
	}

	private static void then(String name, Runnable action, int settle) {
		STEPS.add(new Step(name, () -> true, action, settle));
	}

	private static void shot(String name) {
		then("shot " + name, () -> Screenshot.grab(mc().gameDirectory, "look-" + name + ".png", mc().gameRenderer.mainRenderTarget(), 1, m -> { }), 4);
	}

	private static void scale(int to) {
		then("scale " + to, () -> mc().options.guiScale().set(to), 12);
	}

	/** Presses every side tab of the open screen, and checks that it opens something that leads back. */
	private static void tabs(String where) {
		net.minecraft.client.gui.screens.Screen[] from = new net.minecraft.client.gui.screens.Screen[1];
		then(where + " focus", () -> {
			from[0] = mc().gui.screen();
			from[0].setFocused(tab(from[0], 1));
		}, 14);
		shot(where + "-tab");
		for (int i = 0; i < 5; i++) {
			int index = i;
			then(where + " tab " + i, () -> {
				var tab = tab(from[0], index);
				tab.onClick(null, false);
			}, 6);
			then(where + " back " + i, () -> {
				var opened = mc().gui.screen();
				opened.onClose();
				System.out.println("CALLTEST " + where + " tab " + index + " right=" + (opened != from[0] && mc().gui.screen() == from[0]));
			}, 4);
		}
	}

	private static dev.flowza.flow.ui.SideTab tab(net.minecraft.client.gui.screens.Screen screen, int index) {
		return screen.children().stream().filter(c -> c instanceof dev.flowza.flow.ui.SideTab).map(c -> (dev.flowza.flow.ui.SideTab) c).skip(index).findFirst().orElseThrow();
	}

	/** Drags the way Minecraft reports the left button, which is number 1 since it moved to SDL. */
	private static void drag(String where, java.util.function.Supplier<int[]> from) {
		then(where + " drag", () -> {
			int[] at = from.get();
			var event = new net.minecraft.client.input.MouseButtonEvent(at[0], at[1], new net.minecraft.client.input.MouseButtonInfo(1, 0));
			var screen = mc().gui.screen();
			boolean took = screen.mouseClicked(event, false);
			took &= screen.mouseDragged(event, 60, 25);
			screen.mouseReleased(event);
			System.out.println("CALLTEST " + where + " drag right=" + took);
		}, 4);
		shot(where + "-dragged");
	}

	/** Puts the pointer somewhere without touching the real one. */
	static void point(double x, double y) {
		var screen = mc().gui.screen();
		try {
			for (Object[] at : new Object[][] {{"xpos", x / screen.width * mc().getWindow().getScreenWidth()}, {"ypos", y / screen.height * mc().getWindow().getScreenHeight()}}) {
				var field = net.minecraft.client.MouseHandler.class.getDeclaredField((String) at[0]);
				field.setAccessible(true);
				field.set(mc().mouseHandler, at[1]);
			}
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	private static void wheel() {
		for (int size : new int[] {2, 6, 4}) {
			scale(size);
			then("wheel", () -> {
				mc().gui.setScreen(new EmoteScreen());
				point(mc().gui.screen().width / 2.0, mc().gui.screen().height / 2.0);
			}, 6);
			if (size == 4) {
				shot("wheel");
			}
			then("wheel aim", () -> point(mc().gui.screen().width * 0.7, mc().gui.screen().height * 0.32), 12);
			shot("wheel-" + size);
		}
		then("wheel fps", () -> System.out.println("CALLTEST wheel fps=" + mc().getFps()), 1);
		then("wheel pick", () -> {
			var screen = mc().gui.screen();
			var event = new net.minecraft.client.input.MouseButtonEvent(screen.width * 0.7, screen.height * 0.32, new net.minecraft.client.input.MouseButtonInfo(1, 0));
			screen.mouseClicked(event, false);
			screen.mouseReleased(event);
			var now = Emotes.now(mc().player);
			System.out.println("CALLTEST wheel pick right=" + (mc().gui.screen() == null && now != null && now.emote() == Emotes.Emote.CHEER));
		}, 4);
	}

	static void start() {
		STEPS.add(new Step("title", () -> mc().gui.screen() instanceof TitleScreen && mc().gui.overlay() == null, () -> { }, 30));
		for (int size : new int[] {2, 4, 6, 8, 3}) {
			scale(size);
			shot("title-" + size);
		}
		then("corner", () -> mc().gui.screen().children().stream().filter(c -> c.getClass().getSimpleName().equals("CornerPlate"))
			.forEach(c -> ((dev.flowza.flow.ui.FlowButton) c).onClick(null, false)), 6);
		then("corner back", () -> {
			boolean opened = mc().gui.screen() instanceof FlowMenuScreen;
			mc().gui.screen().onClose();
			System.out.println("CALLTEST corner right=" + (opened && mc().gui.screen() instanceof TitleScreen));
		}, 4);
		drag("title", () -> new int[] {mc().gui.screen().width / 5, mc().gui.screen().height / 2});
		tabs("title");
		then("fps", () -> System.out.println("CALLTEST title fps=" + mc().getFps()), 1);
		then("shop", () -> mc().gui.setScreen(new ShopScreen(null)), 12);
		shot("shop");
		drag("shop", () -> new int[] {60, mc().gui.screen().height / 3});
		// Before any world was opened, which is when items are not ready yet.
		for (String page : new String[] {"Mods", "Today", "Friends", "Record", "Map", "Vision", "Boost", "Look", "Phone"}) {
			then("title menu " + page, () -> mc().gui.setScreen(FlowMenuScreen.at(null, page)), 6);
			if (page.equals("Mods")) {
				shot("title-menu");
			}
		}
		then("title hud editor", () -> mc().gui.setScreen(new dev.flowza.flow.hud.HudEditorScreen(null)), 10);
		shot("title-editor");
		then("world", () -> mc().createWorldOpenFlows().createFreshLevel("looktest-" + System.currentTimeMillis(), MinecraftServer.DEMO_SETTINGS,
			WorldOptions.DEMO_OPTIONS, WorldPresets::createNormalWorldDimensions, mc().gui.screen()), 20);
		STEPS.add(new Step("in world", () -> mc().player != null && mc().gui.screen() == null, () -> { }, 60));
		shot("hud");
		for (int size : new int[] {2, 4, 3}) {
			scale(size);
			then("pause", () -> mc().gui.setScreen(new net.minecraft.client.gui.screens.PauseScreen(true)), 14);
			shot("pause-" + size);
		}
		tabs("pause");
		for (int size : new int[] {2, 4, 3}) {
			scale(size);
			then("menu", () -> mc().gui.setScreen(FlowMenuScreen.at(null, "Today")), 14);
			shot("menu-" + size);
		}
		for (String page : new String[] {"Mods", "Today", "Map", "Look", "Boost", "Record"}) {
			then("menu " + page, () -> mc().gui.setScreen(FlowMenuScreen.at(null, page)), 14);
			shot("menu-" + page.toLowerCase());
		}
		then("menu fps", () -> System.out.println("CALLTEST menu fps=" + mc().getFps()), 1);
		wheel();
		then("phone", () -> mc().gui.setScreen(new PhoneScreen(null)), 14);
		shot("phone");
		for (int from : new int[] {0, 6}) {
			then("dances", () -> mc().gui.setScreen(new DanceSheet(from)), 8);
			shot("dances-" + from);
		}
		then("done", () -> System.out.println("CALLTEST PASS"), 5);
		then("quit", () -> mc().stop(), 200);
		ClientTickEvents.END_CLIENT_TICK.register(mc -> tick());
	}

	private static void tick() {
		if (wait-- > 0 || STEPS.isEmpty()) {
			return;
		}
		Step step = STEPS.getFirst();
		if (step.ready.getAsBoolean()) {
			step.action.run();
			wait = step.settle;
			STEPS.removeFirst();
			stuck = 0;
		} else if (++stuck > 600) {
			System.out.println("CALLTEST FAIL waiting for " + step.name);
			mc().stop();
			STEPS.clear();
		}
	}
}
