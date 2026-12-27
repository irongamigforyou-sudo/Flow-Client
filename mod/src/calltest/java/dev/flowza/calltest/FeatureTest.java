package dev.flowza.calltest;

import dev.flowza.flow.FlowClient;
import dev.flowza.flow.hud.HudEditorScreen;
import dev.flowza.flow.ui.Boost;
import dev.flowza.flow.ui.FlowMenuScreen;
import dev.flowza.flow.world.Waypoints;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

/** One player trying the map, waypoints, vision keys, HUD editor and Boost. */
final class FeatureTest {
	private record Step(String name, BooleanSupplier ready, Runnable action, int settle) {
	}

	private static final List<Step> STEPS = new ArrayList<>();
	private static int wait = 40;
	private static int stuck;
	private static float normal;

	private static Minecraft mc() {
		return Minecraft.getInstance();
	}

	private static void step(String name, BooleanSupplier ready, Runnable action, int settle) {
		STEPS.add(new Step(name, ready, action, settle));
	}

	private static void then(String name, Runnable action, int settle) {
		step(name, () -> true, action, settle);
	}

	private static void shot(String name) {
		then("shot " + name, () -> Screenshot.grab(mc().gameDirectory, name + ".png", mc().gameRenderer.mainRenderTarget(), 1, m -> { }), 4);
	}

	private static void check(String what, boolean right) {
		System.out.println("CALLTEST " + (right ? "right" : "FAIL") + " " + what);
	}

	private static void run(String command) {
		MinecraftServer server = mc().getSingleplayerServer();
		server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command));
	}

	private static float fov() {
		return mc().gameRenderer.mainCamera().getFov();
	}

	static void start() {
		step("title", () -> mc().gui.screen() instanceof TitleScreen && mc().gui.overlay() == null, () -> { }, 20);
		shot("title");
		then("make world", () -> mc().createWorldOpenFlows().createFreshLevel("featuretest-" + System.currentTimeMillis(), MinecraftServer.DEMO_SETTINGS,
			WorldOptions.DEMO_OPTIONS, WorldPresets::createNormalWorldDimensions, mc().gui.screen()), 20);
		step("in world", () -> mc().player != null && mc().gui.screen() == null, () -> {
			for (String id : new String[] {"fps", "ping", "minimap", "coords", "potions", "biome", "speed", "keys", "armor", "day"}) {
				FlowClient.CONFIG.hud.get(id).on = true;
			}
			run("effect give @a minecraft:speed 90 1");
			run("effect give @a minecraft:regeneration 60 0");
			run("time set 3000");
			Waypoints.add("Home");
			Waypoints.here().getLast().x += 12;
			Waypoints.here().getLast().z -= 60;
			mc().player.setYRot(190);
			mc().player.setXRot(0);
		}, 90);
		shot("map-and-hud");
		then("zoom", () -> {
			normal = fov();
			hold(FlowClient.zoomKey);
		}, 30);
		shot("zoomed");
		then("zoom right", () -> {
			check("zoom " + normal + " to " + fov(), fov() < normal / 3.5f);
			hold(null);
		}, 25);
		then("freelook", () -> {
			check("zoom ends at " + fov(), Math.abs(fov() - normal) < 1);
			hold(FlowClient.freelookKey);
		}, 5);
		then("look around", () -> dev.flowza.flow.world.Vision.turned(900, 100), 10);
		shot("freelook");
		then("freelook right", () -> {
			check("player faces " + mc().player.getYRot() + ", camera turned to " + mc().gameRenderer.mainCamera().yRot(), Math.abs(net.minecraft.util.Mth.wrapDegrees(mc().gameRenderer.mainCamera().yRot() - mc().player.getYRot()) - 135) < 2);
			hold(null);
			run("time set 18000");
		}, 25);
		shot("night");
		then("fullbright", () -> FlowClient.CONFIG.fullbright = true, 15);
		shot("fullbright");
		then("fullbright off", () -> {
			FlowClient.CONFIG.fullbright = false;
			run("time set 3000");
		}, 5);
		for (String page : new String[] {"Map", "Vision", "Boost", "Mods"}) {
			then("menu " + page, () -> mc().gui.setScreen(FlowMenuScreen.at(null, page)), 12);
			shot("menu-" + page.toLowerCase());
		}
		then("editor", () -> {
			HudEditorScreen editor = new HudEditorScreen(null);
			mc().gui.setScreen(editor);
			var click = new net.minecraft.client.input.MouseButtonEvent(20, 12, new net.minecraft.client.input.MouseButtonInfo(0, 0));
			editor.mouseClicked(click, false);
			editor.mouseReleased(click);
		}, 12);
		shot("editor");
		then("boost", () -> {
			mc().gui.setScreen(null);
			Boost.start();
		}, 60);
		shot("boosting");
		step("boosted", () -> !Boost.running(), () -> System.out.println("CALLTEST " + Boost.result()), 10);
		shot("boosted");
		then("die", () -> run("kill @a"), 20);
		step("dead", () -> mc().gui.screen() instanceof DeathScreen, () -> mc().player.respawn(), 40);
		then("death marker", () -> check("death marked", Waypoints.here().stream().anyMatch(w -> w.death)), 5);
		then("pass", () -> System.out.println("CALLTEST PASS"), 5);
		then("quit", () -> mc().stop(), 200);
		ClientTickEvents.END_CLIENT_TICK.register(mc -> tick());
	}

	private static KeyMapping held;

	/** Keeps a key down. The game lets go of all keys when its window loses focus, and somebody may be using this PC. */
	private static void hold(KeyMapping key) {
		if (held != null) {
			KeyMapping.set(held.getDefaultKey(), false);
		}
		held = key;
	}

	private static void tick() {
		mc().options.pauseOnLostFocus = false;
		if (held != null) {
			if (!held.isDown()) {
				System.out.println("CALLTEST pressing " + held.getName() + ", focused=" + mc().isWindowActive() + " screen=" + mc().gui.screen());
			}
			KeyMapping.set(held.getDefaultKey(), true);
		}
		if (wait-- > 0 || STEPS.isEmpty()) {
			return;
		}
		Step step = STEPS.getFirst();
		if (step.ready.getAsBoolean()) {
			System.out.println("CALLTEST step " + step.name);
			STEPS.removeFirst();
			wait = step.settle;
			stuck = 0;
			step.action.run();
		} else if (++stuck > 20 * 40) {
			System.out.println("CALLTEST FAIL waiting for " + step.name + " on " + mc().gui.screen());
			mc().stop();
			STEPS.clear();
		}
	}
}
