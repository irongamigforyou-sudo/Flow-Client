package dev.flowza.calltest;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

/** Takes the scenery pictures behind the launcher, in a fresh world. */
final class Scenes {
	private record Step(Runnable action, int ticks) {
	}

	private static final List<Step> STEPS = new ArrayList<>();
	private static int wait = 40;
	private static BlockPos at = BlockPos.ZERO;

	private static Minecraft mc() {
		return Minecraft.getInstance();
	}

	private static void run(String command) {
		MinecraftServer server = mc().getSingleplayerServer();
		server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command));
	}

	static void start() {
		long seed = Long.getLong("flow.seed", 20261226L);
		STEPS.add(new Step(() -> mc().createWorldOpenFlows().createFreshLevel("scenes-" + System.currentTimeMillis(), MinecraftServer.DEMO_SETTINGS,
			new WorldOptions(seed, true, false), WorldPresets::createNormalWorldDimensions, mc().gui.screen()), 200));
		STEPS.add(new Step(() -> {
			mc().gui.hud.toggle();
			run("gamemode spectator @a");
			run("weather clear 1000000");
		}, 10));
		for (String biome : System.getProperty("flow.biomes", "cherry_grove,jagged_peaks,river,mangrove_swamp").split(",")) {
			STEPS.add(new Step(() -> {
				MinecraftServer server = mc().getSingleplayerServer();
				at = server.submit(() -> {
					var level = server.overworld();
					var found = level.findClosestBiome3d(b -> b.unwrapKey().map(k -> k.identifier().getPath().equals(biome)).orElse(false), new BlockPos(0, 80, 0), 6400, 32, 64);
					BlockPos p = found == null ? BlockPos.ZERO : found.getFirst();
					level.getChunk(p.getX() >> 4, p.getZ() >> 4);
					return new BlockPos(p.getX(), Math.max(64, level.getHeight(Heightmap.Types.MOTION_BLOCKING, p.getX(), p.getZ())), p.getZ());
				}).join();
				System.out.println("SCENE " + biome + " " + at);
				run("tp @a " + at.getX() + " " + (at.getY() + 14) + " " + at.getZ() + " 0 8");
			}, 260));
			int[] times = {12300, 1200};
			for (int i = 0; i < 4; i++) {
				int yaw = i * 90 + 45;
				for (int time : times) {
					STEPS.add(new Step(() -> {
						run("time set " + time);
						run("tp @a " + at.getX() + " " + (at.getY() + 14) + " " + at.getZ() + " " + yaw + " 8");
					}, 30));
					STEPS.add(new Step(() -> Screenshot.grab(mc().gameDirectory, biome + "-" + yaw + "-" + time + ".png", mc().gameRenderer.mainRenderTarget(), 1, m -> { }), 3));
				}
			}
		}
		STEPS.add(new Step(() -> mc().stop(), 1000));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (wait-- > 0 || STEPS.isEmpty() || mc.player == null && !(mc.gui.screen() instanceof TitleScreen)) {
				return;
			}
			Step step = STEPS.removeFirst();
			wait = step.ticks;
			step.action.run();
		});
	}
}