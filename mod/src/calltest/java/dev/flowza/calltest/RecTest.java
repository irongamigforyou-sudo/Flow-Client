package dev.flowza.calltest;

import dev.flowza.flow.FlowClient;
import dev.flowza.flow.FlowConfig;
import dev.flowza.flow.rec.Highlights;
import dev.flowza.flow.rec.RecAccess;
import dev.flowza.flow.rec.RecordPage;
import dev.flowza.flow.rec.Recorder;
import dev.flowza.flow.ui.FlowMenuScreen;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.server.MinecraftServer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

/** Records, clips and cuts in a real world, then ends like a crash. */
final class RecTest {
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
		then("shot " + name, () -> Screenshot.grab(mc().gameDirectory, "rec-" + name + ".png", mc().gameRenderer.mainRenderTarget(), 1, m -> { }), 4);
	}

	private static boolean flash;

	private static void when(String name, BooleanSupplier ready, Runnable action, int settle) {
		STEPS.add(new Step(name, ready, action, settle));
	}

	private static void run(String command) {
		MinecraftServer server = mc().getSingleplayerServer();
		server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command));
	}

	/** A white picture and a sharp sound at the same moment, to measure how well they line up in the video. */
	private static void clap() {
		then("clap", () -> {
			flash = true;
			mc().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1, 1));
		}, 5);
		then("clap over", () -> flash = false, 35);
	}

	private static void click(int x, int y) {
		then("click", () -> {
			var event = new MouseButtonEvent(x, y, new MouseButtonInfo(0, 0));
			mc().gui.screen().mouseClicked(event, false);
			mc().gui.screen().mouseReleased(event);
		}, 30);
	}

	private static void page(int tab) {
		then("page " + tab, () -> {
			RecordPage.show(tab);
			mc().gui.setScreen(FlowMenuScreen.at(null, "Record"));
		}, 40);
	}

	static void start() {
		FlowConfig.Rec c = FlowClient.CONFIG.rec;
		c.folder = mc() == null ? "videos" : mc().gameDirectory.toPath().resolve("videos").toAbsolutePath().toString();
		boolean rescue = "rescue".equals(System.getProperty("flow.test"));
		c.replay = !rescue;
		c.clipDeaths = true;
		HudElementRegistry.addLast(FlowClient.id("clap"), (g, delta) -> {
			if (flash) {
				g.fill(0, 0, g.guiWidth(), g.guiHeight(), 0xFFFFFFFF);
			}
		});
		when("title", () -> mc().gui.screen() instanceof TitleScreen && mc().gui.overlay() == null, () -> { }, 30);
		if (rescue) {
			when("rescued", () -> Recorder.lastSaved().startsWith("Rescued"), () -> System.out.println("CALLTEST " + Recorder.lastSaved()), 10);
			then("done", () -> System.out.println("CALLTEST PASS"), 5);
			then("quit", () -> mc().stop(), 200);
			ClientTickEvents.END_CLIENT_TICK.register(mc -> tick());
			return;
		}
		then("world", () -> mc().createWorldOpenFlows().createFreshLevel("rectest-" + System.currentTimeMillis(), MinecraftServer.DEMO_SETTINGS,
			WorldOptions.DEMO_OPTIONS, WorldPresets::createNormalWorldDimensions, mc().gui.screen()), 20);
		when("in world", () -> mc().player != null && mc().gui.screen() == null, () -> {
			run("gamemode creative @a");
			mc().options.getSoundSourceOptionInstance(net.minecraft.sounds.SoundSource.MASTER).set(0.3);
		}, 60);
		when("replaying", Recorder::replaying, () -> System.out.println("CALLTEST " + RecAccess.about() + " fps=" + mc().getFps()), 40);
		then("record", Recorder::toggle, 40);
		clap();
		clap();
		clap();
		page(0);
		shot("recording");
		then("back", () -> mc().gui.setScreen(null), 10);
		then("pause", Recorder::pause, 60);
		then("go on", Recorder::pause, 30);
		then("mark", Recorder::mark, 10);
		clap();
		then("stop", () -> {
			System.out.println("CALLTEST recorded " + Recorder.length() + " fps=" + mc().getFps());
			Recorder.toggle();
		}, 5);
		when("recording saved", () -> Recorder.lastSaved().startsWith("Recording"), () -> Recorder.saveReplay("Clip", 15), 5);
		when("replay saved", () -> Recorder.lastSaved().startsWith("Clip"), () -> run("summon wither ~4 ~ ~ {NoAI:1b}"), 30);
		then("fight", () -> mc().level.entitiesForRendering().forEach(Highlights::attacked), 5);
		then("win", () -> run("kill @e[type=wither]"), 20);
		when("kill saved", () -> Recorder.lastSaved().startsWith("Kill"), () -> run("kill @a"), 20);
		then("respawn", () -> mc().player.respawn(), 20);
		when("death saved", () -> Recorder.lastSaved().startsWith("Death"), () -> { }, 20);
		page(0);
		shot("ready");
		page(2);
		shot("settings");
		page(1);
		when("pictures", () -> RecAccess.count() == 4 && RecAccess.newest() > 0, () -> { }, 60);
		shot("clips");
		click(180, 120);
		click(206, 212);
		shot("cutting");
		then("phone", () -> RecAccess.make("PHONE", false), 5);
		when("gif", () -> !RecAccess.making(), () -> RecAccess.make("GIF", false), 5);
		when("slow", () -> !RecAccess.making(), () -> RecAccess.make("COPY", true), 5);
		when("made", () -> !RecAccess.making(), () -> System.out.println("CALLTEST " + Recorder.lastSaved()), 5);
		then("record again", Recorder::toggle, 120);
		then("done", () -> System.out.println("CALLTEST PASS"), 5);
		// Ends as a crash would, for the rescue test.
		then("crash", () -> Runtime.getRuntime().halt(0), 200);
		ClientTickEvents.END_CLIENT_TICK.register(mc -> tick());
	}
	private static void tick() {
		if (wait-- > 0 || STEPS.isEmpty()) {
			return;
		}
		Step step = STEPS.getFirst();
		if (step.ready.getAsBoolean()) {
			System.out.println("CALLTEST step " + step.name);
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
