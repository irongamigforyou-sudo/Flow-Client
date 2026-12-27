package dev.flowza.flow.cosmetics;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.flowza.shared.Layers;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;

/** Draws hats, wings and everything else with a model. Capes go through Minecraft's own cape. */
public final class CosmeticLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
	/** Set on players that are drawn on a screen. */
	static final RenderStateDataKey<Boolean> PREVIEW = RenderStateDataKey.create(() -> "Flow preview");
	private static final int FULL_LIGHT = 0xF000F0;

	public CosmeticLayer(RenderLayerParent<AvatarRenderState, PlayerModel> parent) {
		super(parent);
	}

	@Override
	public void submit(PoseStack pose, SubmitNodeCollector out, int light, AvatarRenderState state, float yRot, float xRot) {
		List<Cosmetic> worn = state.getData(Wardrobe.WORN);
		if (worn == null || state.isInvisible) {
			return;
		}
		Layers layers = Cosmetic.layers(worn, state.showCape && state.skin.cape() != null, !state.headEquipment.isEmpty());
		// An elytra already fills the space on the back, folded or not. Minecraft hides capes for it too.
		boolean elytra = state.chestEquipment.has(DataComponents.GLIDER);
		for (Cosmetic c : worn) {
			if (c.type == Cosmetic.Type.PET) {
				if (Boolean.TRUE.equals(state.getData(PREVIEW))) {
					// On a screen, the pet sits beside its owner.
					pose.pushPose();
					pose.scale(-1 / 16f, -1 / 16f, 1 / 16f);
					pose.translate(-13, c.data.fly ? -12 : -24, -5);
					model(pose, out, light, c, state.ageInTicks, 0, Layers.ALONE);
					pose.popPose();
				}
				continue;
			}
			if (c.type == Cosmetic.Type.CAPE || c.type == Cosmetic.Type.AURA || !c.type.onHead() && elytra) {
				continue;
			}
			ModelPart bone = c.type.onHead() ? getParentModel().head : getParentModel().body;
			pose.pushPose();
			// Emotes turn and lift the whole player.
			getParentModel().root().translateAndRotate(pose);
			bone.translateAndRotate(pose);
			if (c.type.onHead() && !state.headEquipment.isEmpty()) {
				pose.scale(1.14f, 1.14f, 1.14f);
			} else if (!c.type.onHead() && !state.chestEquipment.isEmpty()) {
				pose.translate(0, 0, 1 / 16f);
			}
			// From the model's upside-down space to Blockbench's, where the neck is at 24.
			pose.scale(-1 / 16f, -1 / 16f, 1 / 16f);
			pose.translate(0, -24, 0);
			model(pose, out, light, c, state.ageInTicks, 0, layers);
			pose.popPose();
		}
	}

	/** Draws a cosmetic's boxes where the pose is, in Blockbench's units. */
	static void model(PoseStack pose, SubmitNodeCollector out, int light, Cosmetic c, float ticks, float walk, Layers layers) {
		Identifier texture = c.texture(0);
		if (texture == null) {
			return;
		}
		RenderType type = RenderTypes.entityCutoutCull(texture);
		for (Cosmetic.Piece piece : c.pieces()) {
			pose.pushPose();
			pose.mulPose(c.place(piece, layers));
			pose.mulPose(piece.at(ticks, walk));
			out.submitCustomGeometry(pose, type, (at, buffer) -> {
				for (Cosmetic.Quad q : piece.quads()) {
					float[] v = q.corners();
					for (int i = 0; i < 20; i += 5) {
						buffer.addVertex(at, v[i], v[i + 1], v[i + 2]).setColor(-1).setUv(v[i + 3], v[i + 4])
							.setOverlay(OverlayTexture.NO_OVERLAY).setLight(q.glow() ? FULL_LIGHT : light).setNormal(at, q.normal());
					}
				}
			});
			pose.popPose();
		}
	}
}