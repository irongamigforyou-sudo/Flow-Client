package dev.flowza.flow.phone;

import com.mojang.blaze3d.platform.NativeImage;
import dev.flowza.flow.FlowClient;
import dev.flowza.flow.ui.Draw;
import dev.flowza.flow.ui.Theme;
import java.nio.ByteBuffer;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.component.ResolvableProfile;

/** One person on a call: their skin moving with their head, or what they see once they flip the camera. */
public final class PeerView {
	final UUID uuid;
	final String name;
	private final Identifier textureId;
	private DynamicTexture texture;
	private Model.Simple model;
	private boolean slim;
	private boolean showingView;
	private boolean micOff;
	private float yaw;
	private float pitch;
	private float shownYaw;
	private float shownPitch;

	PeerView(UUID uuid, String name) {
		this.uuid = uuid;
		this.name = name;
		this.textureId = FlowClient.id("call/" + uuid);
	}

	public static PlayerSkin skin(UUID uuid) {
		return Minecraft.getInstance().playerSkinRenderCache().getOrDefault(ResolvableProfile.createUnresolved(uuid)).playerSkin();
	}

	public static void face(GuiGraphicsExtractor g, UUID uuid, int x, int y, int size) {
		PlayerFaceExtractor.extractRenderState(g, skin(uuid), x, y, size);
	}

	void pose(ByteBuffer data) {
		showingView = data.get() == 1;
		yaw = clean(data.getFloat(), 90);
		pitch = clean(data.getFloat(), 90);
		micOff = data.get() == 1;
	}

	/** Our own preview uses the same drawing as everybody else's. */
	void poseLocal(float yaw, float pitch) {
		this.yaw = clean(yaw, 90);
		this.pitch = clean(pitch, 90);
	}

	private static float clean(float v, float limit) {
		return Float.isFinite(v) ? Math.clamp(v, -limit, limit) : 0;
	}

	boolean micOff() {
		return micOff;
	}

	boolean showingView() {
		return showingView && texture != null;
	}

	void picture(NativeImage image) {
		if (texture != null && texture.getPixels().getWidth() == image.getWidth() && texture.getPixels().getHeight() == image.getHeight()) {
			texture.setPixels(image);
			texture.upload();
		} else {
			texture = new DynamicTexture(() -> "Flow call picture", image);
			// Registering under the same id closes the previous texture.
			Minecraft.getInstance().getTextureManager().register(textureId, texture);
		}
	}

	void close() {
		if (texture != null) {
			Minecraft.getInstance().getTextureManager().release(textureId);
			texture = null;
		}
	}

	/** Fills the rectangle with this person. */
	void draw(GuiGraphicsExtractor g, int x, int y, int w, int h, float loud) {
		if (showingView()) {
			int tw = texture.getPixels().getWidth();
			int th = texture.getPixels().getHeight();
			// Crop to fill, keeping the middle of the picture.
			int sw = Math.min(tw, th * w / h);
			int sh = Math.min(th, tw * h / w);
			g.blit(RenderPipelines.GUI_TEXTURED, textureId, x, y, (tw - sw) / 2f, (th - sh) / 2f, w, h, sw, sh, tw, th);
			return;
		}
		Theme t = Theme.get();
		g.fillGradient(x, y, x + w, y + h, Draw.mix(t.panel(), t.accent(), 0.55f), t.deep());
		shownYaw += (yaw - shownYaw) * 0.25f;
		shownPitch += (pitch - shownPitch) * 0.25f;
		PlayerSkin skin = skin(uuid);
		boolean wantSlim = skin.model() == PlayerModelType.SLIM;
		if (model == null || slim != wantSlim) {
			slim = wantSlim;
			model = new Model.Simple(Minecraft.getInstance().getEntityModels().bakeLayer(slim ? ModelLayers.PLAYER_SLIM : ModelLayers.PLAYER),
				RenderTypes::entityTranslucent);
		}
		double time = Util.getMillis() / 1000.0;
		ModelPart head = model.root().getChild("head");
		head.yRot = (float) Math.toRadians(shownYaw);
		head.xRot = (float) (Math.toRadians(shownPitch) + Math.sin(time * 14) * Math.min(0.10, loud * 0.9));
		model.root().getChild("right_arm").zRot = (float) (0.05 + Math.sin(time * 1.3) * 0.03);
		model.root().getChild("left_arm").zRot = (float) (-0.05 - Math.sin(time * 1.3) * 0.03);
		// The model is drawn much taller than the frame and cut off, for a head-and-shoulders shot.
		int tall = (int) (h * 1.9f);
		int wide = Math.max(w, tall * 3 / 4);
		int left = x + (w - wide) / 2;
		int top = y + h / 7;
		g.enableScissor(x, y, x + w, y + h);
		g.skin(model, skin.body().texturePath(), 0.97f * tall / 2.125f, -4, (float) Math.sin(time * 0.6) * 4, -1.0625f,
			left, top, left + wide, top + tall);
		g.disableScissor();
	}

	public void drawSmall(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		Theme t = Theme.get();
		Minecraft mc = Minecraft.getInstance();
		if (showingView()) {
			draw(g, x, y, w, h, 0);
		} else {
			// 3D pictures ignore the HUD's own scaling, so the small window uses the flat face instead.
			g.fillGradient(x, y, x + w, y + h, Draw.mix(t.panel(), t.accent(), 0.55f), t.deep());
			int bob = Math.round(Math.min(3, FlowClient.phone().voice().level(uuid) * 40));
			face(g, uuid, x + w / 2 - 14, y + 9 - bob, 28);
		}
		String label = Draw.fit(name, w - 8);
		g.fill(x, y + h - 11, x + Draw.width(label) + 8, y + h, Draw.alpha(t.deep(), 0.7f));
		Draw.text(g, label, x + 4, y + h - 9, t.text());
	}
}