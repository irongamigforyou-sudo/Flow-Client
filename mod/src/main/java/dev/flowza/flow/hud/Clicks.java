package dev.flowza.flow.hud;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayDeque;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/** Counts clicks over the last second. */
public final class Clicks {
	private static final ArrayDeque<Long> LEFT = new ArrayDeque<>();
	private static final ArrayDeque<Long> RIGHT = new ArrayDeque<>();

	private Clicks() {
	}

	public static void pressed(InputConstants.Key key) {
		Minecraft mc = Minecraft.getInstance();
		if (mc == null || mc.options == null) {
			return;
		}
		count(LEFT, mc.options.keyAttack, key);
		count(RIGHT, mc.options.keyUse, key);
	}

	private static void count(ArrayDeque<Long> clicks, KeyMapping mapping, InputConstants.Key key) {
		if (KeyMappingHelper.getBoundKeyOf(mapping).equals(key)) {
			clicks.add(System.nanoTime());
		}
	}

	static int left() {
		return recent(LEFT);
	}

	static int right() {
		return recent(RIGHT);
	}

	private static int recent(ArrayDeque<Long> clicks) {
		long cutoff = System.nanoTime() - 1_000_000_000L;
		while (!clicks.isEmpty() && clicks.peek() < cutoff) {
			clicks.poll();
		}
		return clicks.size();
	}
}