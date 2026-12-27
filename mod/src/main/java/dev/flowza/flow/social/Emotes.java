package dev.flowza.flow.social;

import dev.flowza.flow.FlowClient;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Util;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Waves, dances and everything else on the emote wheel. Flow players nearby see them too. */
public final class Emotes {
	private interface Moves {
		/** Bends the model for a moment given in seconds. All angles are in radians. */
		void pose(HumanoidModel<?> m, ModelPart root, float t);
	}

	public enum Emote {
		WAVE("Wave", 2.8f, false, (m, root, t) -> {
			torso(m, 0, 0, -0.07f);
			arm(m.rightArm, -0.12f, 0, 2.5f + sin(t * 11) * 0.32f);
			arm(m.leftArm, 0.05f, 0, -0.12f);
			m.head.zRot = 0.12f + sin(t * 5.5f) * 0.04f;
			m.head.yRot = 0.12f;
		}),
		CLAP("Clap", 3.2f, false, (m, root, t) -> {
			float open = (float) Math.pow(0.5 + 0.5 * Math.cos(t * 15), 1.6);
			torso(m, 0.06f, 0, sin(t * 3.75f) * 0.05f);
			arm(m.rightArm, -1.25f, -0.62f + open * 0.45f, 0);
			arm(m.leftArm, -1.25f, 0.62f - open * 0.45f, 0);
			m.head.xRot = 0.05f + open * 0.08f;
			squat(m, root, 0.25f * (1 - open), 0.1f);
		}),
		CHEER("Cheer", 3.2f, false, (m, root, t) -> {
			float p = t * 1.55f % 1;
			// Down, up through the air, and down again.
			float air = p < 0.25f || p > 0.85f ? 0 : sin((p - 0.25f) / 0.6f * PI);
			float low = p < 0.25f ? sin(p / 0.25f * PI) : p > 0.85f ? sin((p - 0.85f) / 0.15f * PI) * 0.5f : 0;
			squat(m, root, low * 1.6f, 0.14f);
			root.y -= air * 7;
			float up = 1.1f + 1.6f * smooth(0.35f + air * 1.2f - low);
			arm(m.rightArm, -0.25f, 0, up);
			arm(m.leftArm, -0.25f, 0, -up);
			m.rightLeg.xRot = -0.5f * air;
			m.leftLeg.xRot = 0.55f * air;
			m.head.xRot = -0.3f * air;
		}),
		SHRUG("Shrug", 2.2f, false, (m, root, t) -> {
			float up = ease(Math.min(t, 2.2f - t) * 3.5f) + sin(t * 9) * 0.04f;
			torso(m, -0.06f * up, 0, 0.05f * up);
			arm(m.rightArm, -0.6f * up, 0.75f * up, 0.55f * up);
			arm(m.leftArm, -0.6f * up, -0.75f * up, -0.55f * up);
			m.rightArm.y -= 1.2f * up;
			m.leftArm.y -= 1.2f * up;
			m.head.zRot = 0.24f * up;
			m.head.xRot = -0.08f * up;
		}),
		DAB("Dab", 2, false, (m, root, t) -> {
			float hit = Math.min(1, t * 7);
			float up = ease(hit) * (1 + 0.12f * sin(Math.min(1, t * 2.4f) * PI));
			torso(m, 0.12f * up, 0.3f * up, 0.12f * up);
			arm(m.rightArm, -1.95f * up, -0.75f * up, 0.1f);
			arm(m.leftArm, -0.15f * up, 0, -2.05f * up);
			m.head.xRot = 0.6f * up;
			m.head.yRot = 0.6f * up;
			squat(m, root, 0.9f * up, 0.3f);
		}),
		SIT("Sit", 60, false, (m, root, t) -> {
			float breath = sin(t * 1.6f);
			root.y += 10.2f;
			torso(m, -0.16f, 0, 0);
			leg(m.rightLeg, -1.5f, 0.24f, 0.03f);
			leg(m.leftLeg, -1.5f + 0.09f * Math.max(0, sin(t * 3.2f)), -0.24f, -0.03f);
			arm(m.rightArm, 0.5f, 0, 0.3f + breath * 0.02f);
			arm(m.leftArm, 0.5f, 0, -0.3f - breath * 0.02f);
			m.head.xRot += 0.05f + breath * 0.03f;
			m.head.zRot = sin(t * 0.8f) * 0.06f;
		}),
		FLOSS("Floss", 12, true, (m, root, t) -> {
			float p = t * 10.5f;
			float side = snap(p, 0.7f);
			// The arms swing together, one passing in front and one behind, and trade places every time.
			float front = snap(p / 2 + PI / 4, 0.5f) * 0.42f;
			torso(m, 0.04f, side * 0.14f, side * 0.2f);
			root.x += side * 1.2f;
			arm(m.rightArm, front, 0, 0.12f - side * 0.95f);
			arm(m.leftArm, -front, 0, -0.12f - side * 0.95f);
			squat(m, root, 0.35f + 0.55f * Math.abs(sin(p)), 0.13f);
			m.rightLeg.zRot -= side * 0.13f;
			m.leftLeg.zRot -= side * 0.13f;
			m.head.zRot = -side * 0.05f;
		}),
		DISCO("Disco", 12, true, (m, root, t) -> {
			float p = t * 6.2f;
			float beat = snap(p, 0.45f);
			float up = beat * 0.5f + 0.5f;
			torso(m, 0, beat * 0.22f, beat * 0.13f);
			root.x += beat;
			arm(m.rightArm, lerp(-0.75f, -0.3f, up), lerp(-0.35f, 0, up), lerp(-0.45f, 2.45f, up));
			arm(m.leftArm, 0.45f, -0.35f, -0.75f);
			m.head.yRot = beat * 0.5f;
			m.head.xRot = lerp(0.3f, -0.3f, up);
			squat(m, root, 0.3f + 0.8f * Math.abs(sin(p)), 0.18f);
			m.leftLeg.xRot -= 0.35f * up;
		}),
		ROBOT("Robot", 12, true, (m, root, t) -> {
			// Right arm, left arm, head, chest and lean of every pose.
			float[][] poses = {{-1.55f, 0, 0, -1.5f, 0.6f, 0.25f, 0}, {-1.55f, 0, -1.55f, 0, 0, 0, 0.08f}, {0, 1.5f, -1.55f, 0, -0.6f, -0.25f, 0}, {0, 1.5f, 0, -1.5f, 0, 0, -0.08f},
				{-3, 0, 0, -0.1f, 0.6f, 0.3f, 0}, {0, 0.1f, -3, 0, -0.6f, -0.3f, 0}, {-1.55f, 0, -1.55f, 0, 0, 0.5f, 0}, {-1.55f, 0, -1.55f, 0, 0, -0.5f, 0}};
			float at = t * 2.7f;
			int step = (int) at;
			float into = Math.min(1, (at - step) * 5);
			// Motors stop with a little shake.
			float shake = into < 1 ? 0 : (float) Math.exp(-(at - step - 0.2) * 9) * sin(at * 55) * 0.05f;
			float[] a = poses[step % poses.length];
			float[] b = poses[(step + 1) % poses.length];
			float[] v = new float[7];
			for (int i = 0; i < 7; i++) {
				v[i] = lerp(a[i], b[i], into) + shake;
			}
			torso(m, 0, v[5], v[6]);
			arm(m.rightArm, v[0], v[5], v[1]);
			arm(m.leftArm, v[2], v[5], v[3]);
			m.head.yRot = v[4];
			m.head.xRot = 0;
			squat(m, root, step % 2 == 0 ? 0.6f * into : 0.6f * (1 - into), 0.06f);
		}),
		SPIN("Spin", 8, true, (m, root, t) -> {
			// Winds up, goes around twice and comes to a stop, every two seconds.
			float p = t % 2 / 2;
			float go = ease((p - 0.18f) / 0.62f);
			float wind = sin(smooth(p / 0.2f) * PI) - sin(smooth((p - 0.8f) / 0.2f) * PI) * 0.6f;
			float fast = sin(smooth((p - 0.15f) / 0.7f) * PI);
			root.yRot += (go * 4 * PI) % (2 * PI) - wind * 0.45f;
			arm(m.rightArm, -0.9f * fast, -0.7f * fast, lerp(1.35f, 0.25f, fast));
			arm(m.leftArm, -0.9f * fast, 0.7f * fast, lerp(-1.35f, -0.25f, fast));
			m.rightLeg.xRot = 0.55f * fast;
			m.rightLeg.zRot = 0.1f * fast;
			squat(m, root, 1.1f * Math.abs(wind), 0.12f);
			root.y -= fast * 1.6f;
		}),
		JACKS("Jumps", 10, true, (m, root, t) -> {
			float open = 0.5f - (float) Math.cos(t * 9.5f) * 0.5f;
			float air = Math.abs(sin(t * 9.5f));
			arm(m.rightArm, -0.08f, 0, 0.12f + ease(open) * 2.75f);
			arm(m.leftArm, -0.08f, 0, -0.12f - ease(open) * 2.75f);
			m.head.xRot = -0.08f * open;
			squat(m, root, 0.7f * (1 - air), 0);
			leg(m.rightLeg, 0, 0, 0.03f + ease(open) * 0.42f);
			leg(m.leftLeg, 0, 0, -0.03f - ease(open) * 0.42f);
			root.y -= air * 3.4f - ease(open) * 1.05f;
		}),
		HEADBANG("Headbang", 10, true, (m, root, t) -> {
			float p = t * 10.5f;
			float down = (float) Math.pow(0.5 + 0.5 * Math.sin(p), 0.7);
			torso(m, 0.12f + down * 0.3f, 0.12f, 0.08f);
			root.z += 1.5f;
			m.head.xRot = -0.35f + down * 1.15f;
			m.head.zRot = sin(p / 4) * 0.18f;
			// Air guitar: one hand on the neck, the other on the strings.
			arm(m.leftArm, -1.15f + sin(p / 4) * 0.12f, -0.5f, -0.25f);
			arm(m.rightArm, -0.65f + sin(p * 2) * 0.22f, -0.55f, 0.1f);
			squat(m, root, 1 + down * 0.7f, 0);
			m.rightLeg.xRot = -0.28f;
			m.leftLeg.xRot = 0.28f;
		});
		public final String title;
		public final float seconds;
		public final boolean dance;
		private final Moves moves;

		Emote(String title, float seconds, boolean dance, Moves moves) {
			this.title = title;
			this.seconds = seconds;
			this.dance = dance;
			this.moves = moves;
		}
	}

	/** An emote and how many seconds it has been going. */
	public record Playing(Emote emote, float time) {
	}

	private record Started(Emote emote, long at, Vec3 where) {
	}

	public static final RenderStateDataKey<Playing> NOW = RenderStateDataKey.create(() -> "Flow emote");
	private static final Map<UUID, Started> STARTED = new HashMap<>();
	private static CameraType before;

	private Emotes() {
	}

	private static final float PI = (float) Math.PI;

	private static float sin(float a) {
		return (float) Math.sin(a);
	}

	private static float smooth(float v) {
		return Math.clamp(v, 0, 1);
	}

	/** From 0 to 1 with a soft start and end. */
	private static float ease(float v) {
		float c = Math.clamp(v, 0, 1);
		return c * c * (3 - 2 * c);
	}

	private static float lerp(float a, float b, float s) {
		return a + (b - a) * s;
	}

	/** A swing that gets to each side quickly and stays there for a moment, which is what makes a dance hit the beat. */
	private static float snap(float p, float power) {
		float s = sin(p);
		return Math.signum(s) * (float) Math.pow(Math.abs(s), power);
	}

	/** Bends the chest around the neck and takes shoulders and hips along, so nothing comes apart. */
	private static void torso(HumanoidModel<?> m, float x, float y, float z) {
		Quaternionf turn = new Quaternionf().rotationZYX(z, y, x);
		m.body.xRot = x;
		m.body.yRot = y;
		m.body.zRot = z;
		for (ModelPart arm : new ModelPart[] {m.rightArm, m.leftArm}) {
			Vector3f at = turn.transform(new Vector3f(arm.x, arm.y, arm.z));
			arm.x = at.x;
			arm.y = at.y;
			arm.z = at.z;
		}
		Vector3f hips = turn.transform(new Vector3f(0, 12, 0));
		for (ModelPart leg : new ModelPart[] {m.rightLeg, m.leftLeg}) {
			leg.x += hips.x;
			leg.y += hips.y - 12;
			leg.z += hips.z;
		}
	}

	/** Goes down by this many pixels with the feet wide enough apart to stay on the ground. */
	private static void squat(HumanoidModel<?> m, ModelPart root, float down, float wide) {
		float apart = Math.max(wide, (float) Math.acos(1 - Math.clamp(down, 0, 4) / 12));
		root.y += 12 * (1 - (float) Math.cos(apart));
		m.rightLeg.zRot = apart;
		m.leftLeg.zRot = -apart;
	}

	private static void arm(ModelPart arm, float x, float y, float z) {
		arm.xRot = x;
		arm.yRot = y;
		arm.zRot = z;
	}

	private static void leg(ModelPart leg, float x, float y, float z) {
		arm(leg, x, y, z);
	}

	/** Called after Minecraft has posed a player's model, their armor or their cape. */
	public static void pose(HumanoidModel<?> model, Playing playing) {
		ModelPart[] parts = {model.root(), model.head, model.body, model.rightArm, model.leftArm, model.rightLeg, model.leftLeg};
		float[][] before = new float[parts.length][];
		for (int i = 0; i < parts.length; i++) {
			ModelPart p = parts[i];
			before[i] = new float[] {p.x, p.y, p.z, p.xRot, p.yRot, p.zRot};
		}
		playing.emote.moves.pose(model, model.root(), playing.time);
		// Slides from standing into the emote and back out of it.
		float in = ease(Math.min(playing.time, playing.emote.seconds - playing.time) * 5);
		for (int i = 0; i < parts.length && in < 1; i++) {
			ModelPart p = parts[i];
			float[] b = before[i];
			p.x = lerp(b[0], p.x, in);
			p.y = lerp(b[1], p.y, in);
			p.z = lerp(b[2], p.z, in);
			p.xRot = lerp(b[3], p.xRot, in);
			p.yRot = lerp(b[4], p.yRot, in);
			p.zRot = lerp(b[5], p.zRot, in);
		}
	}

	/** You do an emote, and everybody around is told. */
	public static void play(Emote emote) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			return;
		}
		start(mc.player.getUUID(), emote);
		if (before == null) {
			before = mc.options.getCameraType();
			mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
		}
		FlowClient.phone().send("emote", "id", emote.name());
		Quests.count("emote", 1);
	}

	public static void receive(UUID who, String id) {
		for (Emote e : Emote.values()) {
			if (e.name().equals(id)) {
				start(who, e);
			}
		}
	}

	private static void start(UUID who, Emote emote) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level != null && mc.level.getPlayerByUUID(who) != null) {
			STARTED.put(who, new Started(emote, Util.getMillis(), mc.level.getPlayerByUUID(who).position()));
		}
	}

	public static Playing now(AbstractClientPlayer player) {
		Started s = STARTED.get(player.getUUID());
		return s == null ? null : new Playing(s.emote, (Util.getMillis() - s.at) / 1000f);
	}

	/** Emotes end by themselves, or as soon as somebody walks away or gets hit. */
	static void tick(Minecraft mc) {
		if (mc.level == null) {
			STARTED.clear();
			before = null;
			return;
		}
		STARTED.entrySet().removeIf(e -> {
			var p = mc.level.getPlayerByUUID(e.getKey());
			return p == null || p.hurtTime > 0 || p.position().distanceToSqr(e.getValue().where) > 0.15 || Util.getMillis() - e.getValue().at > e.getValue().emote.seconds * 1000;
		});
		if (before != null && mc.player != null && !STARTED.containsKey(mc.player.getUUID())) {
			mc.options.setCameraType(before);
			before = null;
		}
	}
}
