package dev.flowza.calltest;

import dev.flowza.flow.FlowClient;
import dev.flowza.flow.hud.HudEditorScreen;
import dev.flowza.flow.phone.PhoneClient;
import dev.flowza.flow.phone.PhoneScreen;
import dev.flowza.flow.phone.TestAccess;
import dev.flowza.flow.ui.FlowMenuScreen;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

/**
 * Plays through a real call between two copies of the game and takes screenshots. Only used by the
 * callTestA and callTestB run configurations; it is not part of the released mod.
 */
public final class CallTest implements ClientModInitializer {
	private record Step(String name, BooleanSupplier ready, Runnable action, int settle) {
	}

	private final List<Step> steps = new ArrayList<>();
	private final boolean caller = "a".equals(System.getProperty("flow.testRole"));
	private int index;
	private int wait = 40;
	private int stuck;

	private static Minecraft mc() {
		return Minecraft.getInstance();
	}

	private static PhoneClient phone() {
		return FlowClient.phone();
	}

	@Override
	public void onInitializeClient() {
		if ("scenes".equals(System.getProperty("flow.testRole"))) {
			Scenes.start();
			return;
		}
		if ("social".equals(System.getProperty("flow.test"))) {
			SocialTest.start();
			return;
		}
		if ("shop".equals(System.getProperty("flow.test"))) {
			ShopTest.start();
			return;
		}
		if ("look".equals(System.getProperty("flow.test"))) {
			LookTest.start();
			return;
		}
		if ("rec".equals(System.getProperty("flow.test")) || "rescue".equals(System.getProperty("flow.test"))) {
			RecTest.start();
			return;
		}
		if ("features".equals(System.getProperty("flow.test"))) {
			FeatureTest.start();
			return;
		}
		String other = caller ? "FlowTestB" : "FlowTestA";
		step("title", () -> mc().gui.screen() instanceof TitleScreen && mc().gui.overlay() == null, () -> { }, 40);
		step("title fps", () -> true, () -> System.out.println("CALLTEST title fps=" + mc().getFps()), 1);
		shot("title");
		step("online", () -> TestAccess.online(phone()), () -> { }, 60);
		step("make world", () -> true, () -> mc().createWorldOpenFlows().createFreshLevel("calltest-" + System.currentTimeMillis(), MinecraftServer.DEMO_SETTINGS, WorldOptions.DEMO_OPTIONS, WorldPresets::createNormalWorldDimensions, mc().gui.screen()), 20);
		step("in world", () -> mc().player != null && mc().gui.screen() == null, () -> { }, 100);
		if (caller) {
			step("add friend", () -> true, () -> TestAccess.addFriend(phone(), other), 20);
		} else {
			step("accept friend", () -> TestAccess.requests(phone()) > 0, () -> TestAccess.acceptFriends(phone()), 20);
		}
		step("friends", () -> TestAccess.friendOnline(phone()), () -> mc().gui.setScreen(new PhoneScreen(null)), 40);
		shot("phone-home");
		if (caller) {
			step("text and call", () -> true, () -> {
				TestAccess.text(phone(), "come look at this");
				TestAccess.call(phone());
			}, 5);
		} else {
			step("ringing", () -> phone().incoming() != null, () -> mc().gui.setScreen(null), 20);
			shot("ringing-hud");
			step("reopen", () -> true, () -> mc().gui.setScreen(new PhoneScreen(null)), 20);
			shot("ringing-phone");
			step("answer", () -> true, () -> phone().accept(), 5);
		}
		step("connected", () -> phone().firstPeer() != null, () -> mc().gui.setScreen(new PhoneScreen(null)), 60);
		shot("call-skin");
		step("tone", () -> true, () -> {
			if (caller) {
				TestAccess.sendTone(phone());
			}
		}, 25);
		if (!caller) {
			// A 9000-high tone has a loudness of about 0.19.
			step("hear tone", () -> TestAccess.heard(phone()) > 0.12f, () -> System.out.println("CALLTEST heard " + TestAccess.heard(phone())), 5);
		}
		step("flip", () -> true, () -> {
			if (caller) {
				phone().flipCamera();
			}
		}, 100);
		shot("call-flipped");
		step("play during call", () -> true, () -> mc().gui.setScreen(null), 20);
		shot("call-hud");
		step("measure", () -> true, () -> System.out.println("CALLTEST " + TestAccess.report(phone()) + " fps=" + mc().getFps()), 100);
		for (String page : new String[] {"Mods", "Boost", "Look", "Phone"}) {
			step("menu " + page, () -> true, () -> mc().gui.setScreen(FlowMenuScreen.at(null, page)), 14);
			shot("flow-menu-" + page.toLowerCase());
		}
		step("hud editor", () -> true, () -> mc().gui.setScreen(new HudEditorScreen(null)), 20);
		shot("hud-editor");
		step("hang up", () -> true, () -> {
			if (caller) {
				TestAccess.hangUp(phone());
			}
		}, 5);
		step("ended", () -> !phone().inCall(), () -> System.out.println("CALLTEST PASS"), 60);
		step("quit", () -> true, () -> mc().stop(), 200);
		ClientTickEvents.END_CLIENT_TICK.register(mc -> tick());
	}

	private void step(String name, BooleanSupplier ready, Runnable action, int settle) {
		steps.add(new Step(name, ready, action, settle));
	}

	private void shot(String name) {
		step("shot " + name, () -> true, () -> Screenshot.grab(mc().gameDirectory, name + ".png", mc().gameRenderer.mainRenderTarget(), 1, m -> { }), 5);
	}

	private void tick() {
		if (wait-- > 0 || index >= steps.size()) {
			return;
		}
		Step step = steps.get(index);
		if (step.ready.getAsBoolean()) {
			System.out.println("CALLTEST step " + step.name);
			step.action.run();
			wait = step.settle;
			index++;
			stuck = 0;
		} else if (++stuck > 20 * 30) {
			System.out.println("CALLTEST FAIL waiting for " + step.name + " on " + mc().gui.screen());
			mc().stop();
			index = steps.size();
		}
	}
}