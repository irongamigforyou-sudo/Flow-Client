package dev.flowza.flow.cosmetics;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix4f;

/** The little animals that follow players around. They are only drawn, so they can't touch or block anything. */
public final class Pets {
	private static final class Pet {
		Vec3 at;
		Vec3 before;
		float yaw;
		float yawBefore;
		float walk;
		float walkBefore;
		int tricks;
	}

	private static final Map<UUID, Pet> PETS = new HashMap<>();

	private Pets() {
	}

	static Cosmetic of(List<Cosmetic> worn) {
		return worn.stream().filter(c -> c.type == Cosmetic.Type.PET).findFirst().orElse(null);
	}

	static void tick(Minecraft mc) {
		if (mc.level == null || mc.player == null) {
			PETS.clear();
			return;
		}
		if (mc.isPaused()) {
			return;
		}
		PETS.keySet().removeIf(u -> mc.level.getPlayerByUUID(u) == null);
		for (AbstractClientPlayer p : mc.level.players()) {
			Cosmetic c = of(Wardrobe.of(p.getUUID()));
			if (c == null || p.isInvisible() || p.isSpectator() || p.distanceToSqr(mc.player) > 48 * 48) {
				PETS.remove(p.getUUID());
			} else {
				follow(mc, p, c, PETS.computeIfAbsent(p.getUUID(), u -> new Pet()));
			}
		}
	}

	private static void follow(Minecraft mc, AbstractClientPlayer owner, Cosmetic c, Pet pet) {
		double side = Math.toRadians(owner.yBodyRot);
		// Behind the right shoulder.
		Vec3 home = owner.position().add(Math.sin(side) * 0.9 - Math.cos(side) * 1.1, 0, -Math.cos(side) * 0.9 - Math.sin(side) * 1.1);
		if (pet.at == null || pet.at.distanceToSqr(owner.position()) > 14 * 14) {
			pet.at = ground(mc, home, owner.getY(), c);
			pet.yaw = owner.yBodyRot;
			pet.yawBefore = pet.yaw;
			pet.walkBefore = pet.walk;
			pet.before = pet.at;
			return;
		}
		pet.before = pet.at;
		pet.yawBefore = pet.yaw;
		pet.walkBefore = pet.walk;
		double dx = home.x - pet.at.x;
		double dz = home.z - pet.at.z;
		double far = Math.hypot(dx, dz);
		double speed = far < 0.7 ? 0 : Math.min(far, 0.05 + far * 0.13);
		double x = pet.at.x;
		double z = pet.at.z;
		if (speed > 0) {
			x += dx / far * speed;
			z += dz / far * speed;
			pet.yaw = Mth.rotLerp(0.35f, pet.yaw, (float) Math.toDegrees(Math.atan2(-dx, dz)));
		} else {
			// Waiting, it looks up at its owner.
			pet.yaw = Mth.rotLerp(0.15f, pet.yaw, (float) Math.toDegrees(Math.atan2(-(owner.getX() - x), owner.getZ() - z)));
		}
		pet.walk += (float) speed * 5;
		Vec3 goal = ground(mc, new Vec3(x, pet.at.y, z), owner.getY(), c);
		pet.at = new Vec3(x, pet.at.y + (goal.y - pet.at.y) * 0.45, z);
	}

	/** The floor near the owner's feet at this spot. */
	private static Vec3 ground(Minecraft mc, Vec3 at, double ownerY, Cosmetic c) {
		if (c.data.fly) {
			return new Vec3(at.x, ownerY + 1.1, at.z);
		}
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int y = Mth.floor(ownerY + 1.2); y > ownerY - 6; y--) {
			VoxelShape shape = mc.level.getBlockState(pos.set(Mth.floor(at.x), y, Mth.floor(at.z))).getCollisionShape(mc.level, pos);
			if (!shape.isEmpty()) {
				double top = y + shape.max(net.minecraft.core.Direction.Axis.Y);
				if (top <= ownerY + 1.3) {
					return new Vec3(at.x, top, at.z);
				}
			}
		}
		return new Vec3(at.x, ownerY, at.z);
	}

	public static void render(LevelRenderContext context) {
		if (PETS.isEmpty()) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) {
			return;
		}
		float part = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
		float ticks = mc.level.getGameTime() % 1_000_000 + part;
		Vec3 camera = mc.gameRenderer.mainCamera().position();
		PoseStack pose = context.poseStack();
		for (Map.Entry<UUID, Pet> e : PETS.entrySet()) {
			Cosmetic c = of(Wardrobe.of(e.getKey()));
			Pet pet = e.getValue();
			if (c == null || pet.at == null) {
				continue;
			}
			Vec3 at = pet.before.lerp(pet.at, part);
			int light = LightCoordsUtil.getLightCoords(mc.level, BlockPos.containing(at.x, at.y + 0.4, at.z));
			pose.pushPose();
			pose.translate(at.x - camera.x, at.y - camera.y, at.z - camera.z);
			// Models face -z, which is where a yaw of 180 looks.
			pose.mulPose(new Matrix4f().rotationY((float) Math.toRadians(180 - Mth.rotLerp(part, pet.yawBefore, pet.yaw))));
			pose.scale(1 / 16f, 1 / 16f, 1 / 16f);
			CosmeticLayer.model(pose, context.submitNodeCollector(), light, c, ticks, Mth.lerp(part, pet.walkBefore, pet.walk), dev.flowza.shared.Layers.ALONE);
			pose.popPose();
		}
	}
}
