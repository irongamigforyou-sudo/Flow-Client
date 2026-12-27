package dev.flowza.flow.cosmetics;

import dev.flowza.flow.phone.PeerView;
import dev.flowza.flow.social.Emotes;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Util;
import net.minecraft.world.entity.EntityTypes;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Draws you on a screen, wearing cosmetics. */
public final class Person {
	private Person() {
	}

	/** How far a player on a screen is tilted toward the viewer, until somebody drags them. */
	public static final float LEVEL = 8;

	/** Your own look, standing in the middle of an area. Turning 205 faces the viewer a little to the side. */
	public static void draw(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, float scale, float turn, float tilt) {
		draw(g, Wardrobe.mine(), x0, y0, x1, y1, scale, turn, tilt);
	}

	static void draw(GuiGraphicsExtractor g, List<Cosmetic> worn, int x0, int y0, int x1, int y1, float scale, float turn, float tilt) {
		draw(g, worn, null, x0, y0, x1, y1, scale, turn, tilt);
	}

	/** The tilt after dragging this far down. */
	public static float tilted(float tilt, double dy) {
		return Math.clamp(tilt + (float) dy, -60, 60);
	}

	/** Shows an emote, starting over every time it ends. */
	public static void emote(GuiGraphicsExtractor g, Emotes.Emote emote, int x0, int y0, int x1, int y1, float scale) {
		emote(g, emote, Util.getMillis() % (long) (emote.seconds * 1000) / 1000f, x0, y0, x1, y1, scale);
	}

	/** The same in a small space, where pets and auras would only be in the way. */
	public static void small(GuiGraphicsExtractor g, Emotes.Emote emote, int x0, int y0, int x1, int y1, float scale) {
		List<Cosmetic> worn = Wardrobe.mine().stream().filter(c -> c.type != Cosmetic.Type.PET && c.type != Cosmetic.Type.AURA).toList();
		draw(g, worn, new Emotes.Playing(emote, Util.getMillis() % (long) (emote.seconds * 1000) / 1000f), x0, y0, x1, y1, scale, 205, LEVEL);
	}

	/** The same at one moment of it. */
	public static void emote(GuiGraphicsExtractor g, Emotes.Emote emote, float time, int x0, int y0, int x1, int y1, float scale) {
		draw(g, Wardrobe.mine(), new Emotes.Playing(emote, time), x0, y0, x1, y1, scale, 205, LEVEL);
	}

	private static void draw(GuiGraphicsExtractor g, List<Cosmetic> worn, Emotes.Playing emote, int x0, int y0, int x1, int y1, float scale, float turn, float tilt) {
		long now = Util.getMillis();
		AvatarRenderState state = new AvatarRenderState();
		state.entityType = EntityTypes.PLAYER;
		state.skin = PeerView.skin(Minecraft.getInstance().getUser().getProfileId());
		state.boundingBoxWidth = 0.6f;
		state.boundingBoxHeight = 1.8f;
		state.eyeHeight = 1.62f;
		state.ageInTicks = now % 10_000_000 / 50f;
		state.bodyRot = turn;
		state.capeLean = 14 + (float) Math.sin(now / 900.0) * 5;
		Wardrobe.dress(state, worn);
		state.setData(CosmeticLayer.PREVIEW, true);
		if (emote != null) {
			state.setData(Emotes.NOW, emote);
		}
		Quaternionf upright = new Quaternionf().rotateZ((float) Math.PI).rotateX((float) Math.toRadians(-tilt));
		// Emotes stand lower, which leaves room for a jump with a tall hat on.
		g.entity(state, scale, new Vector3f(0, emote == null ? 1.05f : 1.29f, 0), upright, null, x0, y0, x1, y1);
		for (Cosmetic c : worn) {
			if (c.type == Cosmetic.Type.AURA) {
				aura(g, c, (x0 + x1) / 2, (y0 + y1) / 2, scale, now);
			}
		}
	}

	private static void aura(GuiGraphicsExtractor g, Cosmetic c, int cx, int cy, float scale, long now) {
		for (int i = 0; i < 7; i++) {
			double t = (now / 2600.0 + i / 7.0) % 1;
			double a = i * 2.4 + now / 1400.0;
			int size = (int) (4 + 6 * Math.sin(t * Math.PI));
			int x = (int) (cx + Math.cos(a) * scale * 0.62);
			int y = (int) (cy + scale * (0.8 - t * 1.7));
			g.blit(RenderPipelines.GUI_TEXTURED, c.icon(), x - size / 2, y - size / 2, 0, 0, size, size, 96, 96, 96, 96);
		}
	}
}
