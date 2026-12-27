package dev.flowza.flow.world;

import com.mojang.blaze3d.platform.NativeImage;
import dev.flowza.flow.FlowClient;
import dev.flowza.flow.ui.Draw;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;

/**
 * A map of the land around you in the colors of the real blocks. It shows terrain and waypoints, and never mobs or
 * other players, which servers count as cheating.
 */
public final class Minimap {
	public static final int SIZE = 96;
	/** The map remembers a square this wide, wrapping around as you walk. */
	private static final int SPAN = 256;
	private static final int PIXELS = 192;
	private static final int COLUMNS_PER_TICK = 1600;
	private static final Identifier ID = FlowClient.id("minimap");

	private static final int[] COLOR = new int[SPAN * SPAN];
	private static final long[] PLACE = new long[SPAN * SPAN];
	private static final short[] HEIGHT = new short[SPAN * SPAN];
	private static DynamicTexture texture;
	private static ClientLevel seen;
	private static int cursor;
	private static long drawn;

	private Minimap() {
	}

	private static int slot(int x, int z) {
		return (z & SPAN - 1) * SPAN + (x & SPAN - 1);
	}

	/** How many blocks there are from the middle to the edge. */
	private static float reach() {
		return 24 * FlowClient.CONFIG.mapReach;
	}

	static void tick(Minecraft mc) {
		if (mc.level == null || mc.player == null || !FlowClient.CONFIG.hud.get("minimap").on) {
			return;
		}
		if (seen != mc.level) {
			seen = mc.level;
			java.util.Arrays.fill(PLACE, Long.MIN_VALUE);
			cursor = 0;
		}
		int r = Math.min(SPAN / 2 - 2, (int) Math.ceil(reach() * (FlowClient.CONFIG.mapRound ? 1 : 1.42f)) + 3);
		int side = r * 2;
		int px = mc.player.getBlockX();
		int pz = mc.player.getBlockZ();
		boolean ceiling = mc.level.dimensionType().hasCeiling();
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		ChunkAccess chunk = null;
		for (int i = 0; i < COLUMNS_PER_TICK; i++) {
			cursor = (cursor + 1) % (side * side);
			int x = px - r + cursor % side;
			int z = pz - r + cursor / side;
			if (chunk == null || chunk.getPos().x() != x >> 4 || chunk.getPos().z() != z >> 4) {
				chunk = mc.level.getChunk(x >> 4, z >> 4, ChunkStatus.FULL, false);
			}
			if (chunk != null) {
				look(mc.level, chunk, pos, x, z, ceiling, mc.player.getBlockY());
			}
		}
	}

	private static void look(ClientLevel level, ChunkAccess chunk, BlockPos.MutableBlockPos pos, int x, int z, boolean ceiling, int playerY) {
		int low = level.getMinY();
		int y;
		if (ceiling) {
			// Under a roof, the map shows the floor at your height: the first ground below open space.
			y = Math.min(playerY + 6, level.getMaxY());
			while (y > low && !chunk.getBlockState(pos.set(x, y, z)).isAir()) {
				y--;
			}
		} else {
			y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
		}
		BlockState state = chunk.getBlockState(pos.set(x, y, z));
		// Grass and ferns would hide the ground, but flowers are nice to see.
		while (y > low && (state.getMapColor(level, pos) == MapColor.NONE || state.canBeReplaced() && state.getFluidState().isEmpty() && !state.is(Blocks.SNOW))) {
			state = chunk.getBlockState(pos.set(x, --y, z));
		}
		Minecraft mc = Minecraft.getInstance();
		int color = BlockTints.color(mc, level, state, pos);
		float shade = 1;
		if (state.is(Blocks.WATER)) {
			int depth = 1;
			while (depth < 14 && y - depth > low && chunk.getBlockState(pos.set(x, y - depth, z)).is(Blocks.WATER)) {
				depth++;
			}
			int floor = BlockTints.color(mc, level, chunk.getBlockState(pos.set(x, y - depth, z)), pos);
			color = Draw.mix(floor, color, Math.min(0.94f, 0.58f + depth * 0.05f));
		} else {
			int north = slot(x - 1, z - 1);
			if (PLACE[north] == place(x - 1, z - 1)) {
				shade += Math.clamp((y - HEIGHT[north]) * 0.12f, -0.36f, 0.24f);
			}
		}
		int slot = slot(x, z);
		PLACE[slot] = place(x, z);
		HEIGHT[slot] = (short) y;
		COLOR[slot] = Draw.shade(color, shade);
	}
	private static long place(int x, int z) {
		return (long) x << 32 | z & 0xFFFFFFFFL;
	}

	/** Draws the map at the origin, SIZE wide and tall, with your position under it. */
	public static void draw(GuiGraphicsExtractor g, Minecraft mc) {
		boolean round = FlowClient.CONFIG.mapRound;
		if (!round) {
			g.fill(-3, -3, SIZE + 3, SIZE + 3, 0xFF000000);
			g.fill(-2, -2, SIZE + 2, SIZE + 2, 0xFF8E9299);
			g.fill(-1, -1, SIZE + 1, SIZE + 1, 0xFF000000);
		}
		if (mc.player == null || mc.level == null) {
			Draw.center(g, "Minimap", SIZE / 2, SIZE / 2 - 4, 0xFFFFFFFF);
			return;
		}
		double yaw = FlowClient.CONFIG.mapTurns ? Math.toRadians(mc.player.getYRot() + 180) : 0;
		float cos = (float) Math.cos(yaw);
		float sin = (float) Math.sin(yaw);
		long now = Util.getMillis();
		if (texture == null) {
			texture = new DynamicTexture("Flow minimap", PIXELS, PIXELS, true);
			mc.getTextureManager().register(ID, texture);
		}
		if (now - drawn > 32) {
			drawn = now;
			compose(mc, cos, sin, round);
		}
		g.blit(RenderPipelines.GUI_TEXTURED, ID, 0, 0, 0, 0, SIZE, SIZE, PIXELS, PIXELS, PIXELS, PIXELS);
		String dimension = Waypoints.dimension(mc);
		if (FlowClient.CONFIG.waypoints) {
			for (Waypoint w : Waypoints.here()) {
				if (w.on && w.dimension.equals(dimension)) {
					float[] p = on(w.x + 0.5 - mc.player.getX(), w.z + 0.5 - mc.player.getZ(), cos, sin, round, SIZE / 2f - 5);
					int x = Math.round(p[0]);
					int y = Math.round(p[1]);
					g.fill(x - 5, y - 5, x + 5, y + 5, 0xFF000000);
					g.fill(x - 4, y - 4, x + 4, y + 4, 0xFF000000 | w.color);
					Draw.center(g, w.death ? "x" : w.name.isEmpty() ? "?" : w.name.substring(0, 1).toUpperCase(Locale.ROOT), x, y - 4, 0xFFFFFFFF);
				}
			}
		}
		g.pose().pushMatrix();
		g.pose().translate(SIZE / 2f, SIZE / 2f);
		g.pose().rotate((float) (Math.toRadians(mc.player.getYRot() + 180) - yaw));
		arrow(g, 1, 0xFF000000);
		arrow(g, 0, 0xFFFFFFFF);
		g.pose().popMatrix();
		letter(g, "N", 0, -1, cos, sin, round);
		letter(g, "E", 1, 0, cos, sin, round);
		letter(g, "S", 0, 1, cos, sin, round);
		letter(g, "W", -1, 0, cos, sin, round);
		Draw.center(g, mc.player.getBlockX() + ", " + mc.player.getBlockY() + ", " + mc.player.getBlockZ(), SIZE / 2, SIZE + 5, 0xFFFFFFFF);
	}

	/** You, pointing where you look: rows that get wider, with a notch at the back. */
	private static void arrow(GuiGraphicsExtractor g, int more, int color) {
		int[] wide = {1, 1, 2, 2, 3, 3, 4, 4};
		for (int i = 0; i < wide.length; i++) {
			int notch = more == 0 ? Math.max(0, i - 5) : 0;
			g.fill(-wide[i] - more, i - 5 - more, -notch, i - 4 + more, color);
			g.fill(notch, i - 5 - more, wide[i] + more, i - 4 + more, color);
		}
	}

	/** The four directions sit on the frame and go around it when the map turns with you. */
	private static void letter(GuiGraphicsExtractor g, String s, int x, int z, float cos, float sin, boolean round) {
		float[] p = on(x * 1e6, z * 1e6, cos, sin, round, SIZE / 2f - 2);
		Draw.center(g, s, Math.round(p[0]), Math.round(p[1]) - 4, 0xFFFFFFFF);
	}

	private static void compose(Minecraft mc, float cos, float sin, boolean round) {
		NativeImage image = texture.getPixels();
		float half = PIXELS / 2f;
		float scale = reach() / half;
		double px = mc.player.getX();
		double pz = mc.player.getZ();
		for (int v = 0; v < PIXELS; v++) {
			for (int u = 0; u < PIXELS; u++) {
				float a = u + 0.5f - half;
				float b = v + 0.5f - half;
				float edge = round ? half - (float) Math.sqrt(a * a + b * b) : 9;
				if (edge < 6) {
					image.setPixel(u, v, edge <= 0 ? 0 : edge < 2 || edge >= 4 ? 0xFF000000 : 0xFF8E9299);
					continue;
				}
				int x = (int) Math.floor(px + (a * cos - b * sin) * scale);
				int z = (int) Math.floor(pz + (a * sin + b * cos) * scale);
				int slot = slot(x, z);
				image.setPixel(u, v, PLACE[slot] == place(x, z) ? COLOR[slot] : 0xFF101114);
			}
		}
		texture.upload();
	}

	/** Where something this many blocks away is on the map, kept on the edge when it is further than the map shows. */
	private static float[] on(double east, double south, float cos, float sin, boolean round, float limit) {
		double dx = east / reach() * SIZE / 2;
		double dz = south / reach() * SIZE / 2;
		double a = dx * cos + dz * sin;
		double b = -dx * sin + dz * cos;
		double far = round ? Math.hypot(a, b) : Math.max(Math.abs(a), Math.abs(b));
		double by = far > limit ? limit / far : 1;
		return new float[] {(float) (SIZE / 2.0 + a * by), (float) (SIZE / 2.0 + b * by)};
	}
}