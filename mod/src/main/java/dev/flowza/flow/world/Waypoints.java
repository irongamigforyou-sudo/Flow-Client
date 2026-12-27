package dev.flowza.flow.world;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import dev.flowza.flow.FlowClient;
import dev.flowza.flow.ui.Draw;
import dev.flowza.flow.ui.Icon;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/** Your waypoints, kept apart for every world and server. */
public final class Waypoints {
	public static final int[] COLORS = {0x3F7BFF, 0x35B56A, 0xFFC95C, 0xFF7A2F, 0xFF6FA5, 0xB07CFF, 0x4FD8E8, 0xFFFFFF};
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("flow-waypoints.json");
	private static Map<String, List<Waypoint>> all;
	private static boolean dead;

	private Waypoints() {
	}

	private static void load() {
		all = new LinkedHashMap<>();
		if (Files.exists(FILE)) {
			try {
				Map<String, List<Waypoint>> read = GSON.fromJson(Files.readString(FILE), new TypeToken<Map<String, List<Waypoint>>>() { }.getType());
				if (read != null) {
					all = read;
				}
			} catch (IOException | RuntimeException e) {
				FlowClient.LOG.warn("Could not read {}", FILE, e);
			}
		}
	}

	public static void save() {
		try {
			Files.writeString(FILE, GSON.toJson(all));
		} catch (IOException e) {
			FlowClient.LOG.warn("Could not save {}", FILE, e);
		}
	}

	private static String world(Minecraft mc) {
		if (mc.getSingleplayerServer() != null) {
			return "world " + mc.getSingleplayerServer().getWorldData().getLevelName();
		}
		return mc.getCurrentServer() == null ? "elsewhere" : mc.getCurrentServer().ip;
	}

	/** The waypoints of the world you are in. */
	public static List<Waypoint> here() {
		if (all == null) {
			load();
		}
		return all.computeIfAbsent(world(Minecraft.getInstance()), k -> new ArrayList<>());
	}

	public static String dimension(Minecraft mc) {
		return mc.level.dimension().identifier().toString();
	}

	/** Marks where you are standing. */
	public static Waypoint add(String name) {
		dev.flowza.flow.social.Quests.count("waypoint", 1);
		Minecraft mc = Minecraft.getInstance();
		List<Waypoint> here = here();
		Waypoint w = new Waypoint();
		w.name = name.isBlank() ? "Place " + (here.stream().filter(o -> !o.death).count() + 1) : name.strip();
		w.x = mc.player.getBlockX();
		w.y = mc.player.getBlockY();
		w.z = mc.player.getBlockZ();
		w.dimension = dimension(mc);
		w.color = COLORS[here.size() % COLORS.length];
		here.add(w);
		save();
		return w;
	}

	public static void remove(Waypoint w) {
		here().remove(w);
		save();
	}

	static void tick(Minecraft mc) {
		if (mc.player == null) {
			dead = false;
			return;
		}
		boolean now = mc.player.isDeadOrDying();
		if (now && !dead && FlowClient.CONFIG.deathMarker) {
			here().removeIf(w -> w.death);
			Waypoint w = add("Last death");
			w.death = true;
			w.color = 0xFF5C5C;
			save();
		}
		dead = now;
	}

	/** Where a spot in the world is on the screen right now, or null when it is behind you. */
	public static float[] onScreen(Minecraft mc, Vec3 at, int width, int height) {
		Camera camera = mc.gameRenderer.mainCamera();
		Vec3 d = at.subtract(camera.position());
		Vector4f p = camera.getViewRotationProjectionMatrix(new Matrix4f()).transform(new Vector4f((float) d.x, (float) d.y, (float) d.z, 1));
		if (p.w <= 0.05f) {
			return null;
		}
		return new float[] {(p.x / p.w * 0.5f + 0.5f) * width, (0.5f - p.y / p.w * 0.5f) * height};
	}

	public static void draw(GuiGraphicsExtractor g, Minecraft mc) {
		if (!FlowClient.CONFIG.waypoints || mc.level == null || mc.player == null) {
			return;
		}
		String dimension = dimension(mc);
		for (Waypoint w : here()) {
			if (w.on && w.dimension.equals(dimension)) {
				marker(g, mc, new Vec3(w.x + 0.5, w.y + 1.4, w.z + 0.5), w.name, w.color, w.death ? Icon.CLOSE : Icon.PIN, 1);
			}
		}
	}

	/** A floating label over a spot, with its name only while you look near it. */
	public static void marker(GuiGraphicsExtractor g, Minecraft mc, Vec3 at, String name, int color, Icon icon, float strength) {
		float[] p = onScreen(mc, at, g.guiWidth(), g.guiHeight());
		if (p == null || p[0] < -30 || p[1] < -30 || p[0] > g.guiWidth() + 30 || p[1] > g.guiHeight() + 30) {
			return;
		}
		double distance = Math.sqrt(mc.player.position().distanceToSqr(at));
		double off = Math.hypot(p[0] - g.guiWidth() / 2.0, p[1] - g.guiHeight() / 2.0);
		float see = strength * (float) Math.clamp((distance - 2) / 4, 0.15, 1);
		int solid = Draw.alpha(0xFF000000 | color, see);
		g.pose().pushMatrix();
		g.pose().translate(p[0], p[1]);
		g.fill(-7, -7, 7, 7, Draw.alpha(0xFF000000, see * 0.8f));
		g.fill(-6, -6, 6, 6, solid);
		if (icon == Icon.PIN) {
			Draw.center(g, name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase(Locale.ROOT), 0, -4, Draw.alpha(0xFFFFFFFF, see));
		} else {
			Draw.icon(g, icon, 0, 0, 10, Draw.alpha(0xFFFFFFFF, see));
		}
		if (off < 46) {
			String label = name + "  " + (distance < 1000 ? Math.round(distance) + " m" : String.format("%.1f km", distance / 1000));
			int w = Draw.width(label) + 10;
			g.fill(-w / 2, 10, w / 2, 22, Draw.alpha(0xFF000000, see * 0.45f));
			Draw.center(g, label, 0, 12, Draw.alpha(0xFFFFFFFF, see));
		}
		g.pose().popMatrix();
	}
}
