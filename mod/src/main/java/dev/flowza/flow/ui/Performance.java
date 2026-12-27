package dev.flowza.flow.ui;

import dev.flowza.flow.FlowClient;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.server.level.ParticleStatus;

/** One-tap video settings. The old values are kept so they can be put back. */
final class Performance {
	record Level(String name, int distance, int simulation, double entities, CloudStatus clouds, ParticleStatus particles, boolean shadows, int blend) {
	}

	/** From the best looking to the fastest. */
	static final Level[] LEVELS = {
		new Level("Best looking", 20, 10, 1.25, CloudStatus.FANCY, ParticleStatus.ALL, true, 3),
		new Level("Great", 16, 8, 1.0, CloudStatus.FAST, ParticleStatus.ALL, true, 2),
		new Level("Balanced", 12, 8, 1.0, CloudStatus.FAST, ParticleStatus.DECREASED, true, 2),
		new Level("Fast", 10, 6, 0.75, CloudStatus.OFF, ParticleStatus.DECREASED, false, 1),
		new Level("Highest FPS", 8, 5, 0.5, CloudStatus.OFF, ParticleStatus.MINIMAL, false, 0),
	};

	private Performance() {
	}

	static void keepOld() {
		if (FlowClient.CONFIG.beforePreset == null) {
			FlowClient.CONFIG.beforePreset = remember(Minecraft.getInstance().options);
		}
	}

	static void apply(Level level) {
		keepOld();
		Options o = Minecraft.getInstance().options;
		o.renderDistance().set(level.distance);
		o.simulationDistance().set(level.simulation);
		o.entityDistanceScaling().set(level.entities);
		o.cloudStatus().set(level.clouds);
		o.particles().set(level.particles);
		o.entityShadows().set(level.shadows);
		o.biomeBlendRadius().set(level.blend);
		o.improvedTransparency().set(false);
		o.vignette().set(false);
		o.enableVsync().set(false);
		o.framerateLimit().set(260);
		finish(o);
	}

	static void undo() {
		Map<String, String> old = FlowClient.CONFIG.beforePreset;
		if (old == null) {
			return;
		}
		Options o = Minecraft.getInstance().options;
		o.renderDistance().set(Integer.parseInt(old.get("renderDistance")));
		o.simulationDistance().set(Integer.parseInt(old.get("simulationDistance")));
		o.entityDistanceScaling().set(Double.parseDouble(old.get("entityDistance")));
		o.cloudStatus().set(CloudStatus.valueOf(old.get("clouds")));
		o.particles().set(ParticleStatus.valueOf(old.get("particles")));
		o.entityShadows().set(Boolean.parseBoolean(old.get("entityShadows")));
		o.biomeBlendRadius().set(Integer.parseInt(old.get("biomeBlend")));
		o.improvedTransparency().set(Boolean.parseBoolean(old.get("transparency")));
		o.vignette().set(Boolean.parseBoolean(old.get("vignette")));
		o.enableVsync().set(Boolean.parseBoolean(old.get("vsync")));
		o.framerateLimit().set(Integer.parseInt(old.get("fpsLimit")));
		FlowClient.CONFIG.beforePreset = null;
		finish(o);
	}

	private static Map<String, String> remember(Options o) {
		Map<String, String> old = new LinkedHashMap<>();
		put(old, "renderDistance", o.renderDistance());
		put(old, "simulationDistance", o.simulationDistance());
		put(old, "entityDistance", o.entityDistanceScaling());
		old.put("clouds", o.cloudStatus().get().name());
		old.put("particles", o.particles().get().name());
		put(old, "entityShadows", o.entityShadows());
		put(old, "biomeBlend", o.biomeBlendRadius());
		put(old, "transparency", o.improvedTransparency());
		put(old, "vignette", o.vignette());
		put(old, "vsync", o.enableVsync());
		put(old, "fpsLimit", o.framerateLimit());
		return old;
	}

	private static void put(Map<String, String> map, String key, OptionInstance<?> option) {
		map.put(key, String.valueOf(option.get()));
	}

	private static void finish(Options o) {
		o.save();
		FlowClient.CONFIG.save();
	}
}