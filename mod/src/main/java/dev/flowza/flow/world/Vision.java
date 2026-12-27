package dev.flowza.flow.world;

import dev.flowza.flow.FlowClient;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;

/** Zoom, freelook and fullbright. Each one has its own switch because some servers don't allow all of them. */
public final class Vision {
	private static float zoom = 1;
	private static float wanted = 4;
	private static boolean zooming;
	private static long lastFrame;
	private static boolean looking;
	private static float yaw;
	private static float pitch;
	private static CameraType before;

	private Vision() {
	}

	static void tick(Minecraft mc) {
		boolean free = mc.gui.screen() == null && mc.player != null;
		boolean now = free && FlowClient.CONFIG.zoom && FlowClient.zoomKey.isDown();
		if (now && !zooming) {
			wanted = FlowClient.CONFIG.zoomPower;
		}
		zooming = now;
		boolean look = free && FlowClient.CONFIG.freelook && FlowClient.freelookKey.isDown();
		if (look != looking) {
			looking = look;
			if (look) {
				yaw = mc.player.getYRot();
				pitch = mc.player.getXRot();
				before = mc.options.getCameraType();
				mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			} else {
				mc.options.setCameraType(before);
			}
		}
		while (FlowClient.brightKey.consumeClick()) {
			FlowClient.CONFIG.fullbright = !FlowClient.CONFIG.fullbright;
		}
	}

	/** Called once per frame with the normal field of view. */
	public static float fov(float fov) {
		long now = Util.getMillis();
		float step = Math.min(1, (now - lastFrame) / 1000f * 14);
		lastFrame = now;
		zoom += ((zooming ? wanted : 1) - zoom) * step;
		if (Math.abs(zoom - 1) < 0.005f && !zooming) {
			zoom = 1;
		}
		return fov / zoom;
	}

	/** Scrolling while zoomed goes closer or further instead of changing the held item. */
	public static boolean scrolled(double amount) {
		if (!zooming || amount == 0) {
			return false;
		}
		wanted = Math.clamp(wanted * (amount > 0 ? 1.2f : 1 / 1.2f), 1.5f, 40);
		return true;
	}

	public static boolean looking() {
		return looking;
	}

	public static float yaw() {
		return yaw;
	}

	public static float pitch() {
		return pitch;
	}

	/** Mouse movement. Returns how much of it still turns the player: none in freelook, less while zoomed. */
	public static double turned(double dx, double dy) {
		if (looking) {
			yaw += (float) dx * 0.15f;
			pitch = Mth.clamp(pitch + (float) dy * 0.15f, -90, 90);
			return 0;
		}
		return zoom > 1 ? 1 / Math.sqrt(zoom) / Math.sqrt(Math.sqrt(zoom)) : 1;
	}
}
