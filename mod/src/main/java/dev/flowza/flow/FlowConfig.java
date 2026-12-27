package dev.flowza.flow;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;

/** Everything the player can customize in game, saved to config/flow-client.json. */
public final class FlowConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("flow-client.json");

	private static final int LOOK = 5;
	private static final Map<String, float[]> FIRST_PLACES = Map.ofEntries(Map.entry("ping", new float[] {0.006f, 0.066f}), Map.entry("cps", new float[] {0.006f, 0.12f}),
		Map.entry("coords", new float[] {0.006f, 0.174f}), Map.entry("facing", new float[] {0.006f, 0.228f}), Map.entry("biome", new float[] {0.006f, 0.282f}),
		Map.entry("speed", new float[] {0.006f, 0.336f}), Map.entry("day", new float[] {0.006f, 0.39f}), Map.entry("clock", new float[] {0.994f, 0.46f}),
		Map.entry("memory", new float[] {0.994f, 0.514f}), Map.entry("server", new float[] {0.994f, 0.568f}), Map.entry("played", new float[] {0.994f, 0.622f}),
		Map.entry("saturation", new float[] {0.74f, 0.9f}), Map.entry("potions", new float[] {0.006f, 0.55f}), Map.entry("keys", new float[] {0.994f, 0.8f}),
		Map.entry("call", new float[] {0.994f, 0.5f}));

	public static final class Hud {
		public boolean on;
		/** Position as a share of the free space, so the layout survives window and GUI scale changes. */
		public float x;
		public float y;
		public float scale = 1;
		/** How solid the panel behind the piece is. */
		public float see = 0.45f;
		/** The text color, or 0 for the theme's accent. */
		public int color;

		public Hud() {
		}

		public Hud(boolean on, float x, float y) {
			this.on = on;
			this.x = x;
			this.y = y;
		}
	}

	public int theme = 0;
	public int customAccent = 0;
	public boolean flowTitleScreen = true;
	/** Flow's tabs on the side of the pause menu. */
	public boolean pauseTabs = true;
	public Map<String, Hud> hud = new LinkedHashMap<>();
	/** Which design of the HUD this file was saved with. */
	public int look = 0;

	public boolean waypoints = true;
	public boolean deathMarker = true;
	/** How far the minimap reaches, in steps of 24 blocks. */
	public int mapReach = 2;
	public boolean mapRound = false;
	public boolean mapTurns = true;
	public boolean zoom = true;
	public float zoomPower = 4;
	public boolean freelook = true;
	public boolean fullbright = false;
	/** The frame rate the Boost test tries to reach. */
	public int boostGoal = 240;

	/** How Flow Recorder records. */
	public static final class Rec {
		public boolean replay;
		public int replaySeconds = 30;
		public boolean clipKills = true;
		public boolean clipDeaths;
		public int fps = 60;
		/** Height of the video, or 0 to follow the window. */
		public int height;
		public int quality = 1;
		public boolean hevc;
		public boolean game = true;
		/** Everything else that plays on this PC, such as Discord. */
		public boolean others;
		public boolean mic;
		public float gameVolume = 1;
		public float othersVolume = 1;
		public float micVolume = 1;
		/** Keeps every sound as a track of its own too, for editing. */
		public boolean separate;
		public boolean countdown;
		/** Where videos go. Empty means the Flow folder in Videos. */
		public String folder = "";
	}

	public Rec rec = new Rec();

	/** WebSocket address of the call server, such as wss://calls.example.com. Empty means phones are offline. */
	public String relay = "";
	public boolean shareServer = true;
	public boolean doNotDisturb = false;
	public int wallpaper = 0;
	public float callVolume = 1;
	public float micGate = 0.012f;
	/** Width of the picture sent when the camera is flipped. */
	public int videoWidth = 320;
	public int videoFps = 12;
	public int snakeBest = 0;

	/** Video settings from before a performance preset was applied, so it can be undone. */
	public Map<String, String> beforePreset = null;

	public static FlowConfig load() {
		FlowConfig config = null;
		if (Files.exists(FILE)) {
			try {
				config = GSON.fromJson(Files.readString(FILE), FlowConfig.class);
			} catch (Exception e) {
				FlowClient.LOG.warn("Could not read {}, using defaults", FILE, e);
			}
		}
		if (config == null) {
			config = new FlowConfig();
		}
		if (config.hud == null) {
			config.hud = new LinkedHashMap<>();
		}
		if (config.look < LOOK) {
			if (config.look < 3) {
				// The pieces were drawn anew and changed size, so they start at their new places.
				config.mapRound = false;
				config.hud.values().forEach(h -> h.x = -1);
			}
			if (config.look < 4) {
				// Older versions switched pieces on by themselves. Only the two that show up when they are needed stay.
				config.hud.forEach((id, h) -> h.on = id.equals("recording") || id.equals("call"));
			}
			// The first places were too close together. Pieces that were never moved go to the new ones.
			config.hud.forEach((id, h) -> {
				float[] first = FIRST_PLACES.get(id);
				if (first != null && Math.abs(h.x - first[0]) < 0.0005f && Math.abs(h.y - first[1]) < 0.0005f) {
					h.x = -1;
				}
			});
			config.look = LOOK;
		}
		if (config.rec == null) {
			config.rec = new Rec();
		}
		String override = System.getProperty("flow.relay");
		if (override != null) {
			config.relay = override;
		}
		return config;
	}

	public void save() {
		try {
			Files.createDirectories(FILE.getParent());
			Files.writeString(FILE, GSON.toJson(this));
		} catch (IOException e) {
			FlowClient.LOG.warn("Could not save {}", FILE, e);
		}
	}
}