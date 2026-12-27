package dev.flowza.flow.ui;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import dev.flowza.flow.FlowClient;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/** The profile's scenery behind Flow's screens. The launcher leaves the picture you chose there in the config folder. */
public final class Backdrop {
	private static final Path CHOSEN = FabricLoader.getInstance().getConfigDir().resolve("flow-scene.img");
	private static final Identifier ID = FlowClient.id("backdrop");
	private static boolean asked;
	private static int width;
	private static int height;

	private Backdrop() {
	}

	private static final class Smooth extends DynamicTexture {
		Smooth(NativeImage image) {
			super(() -> "Flow scenery", image);
			sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
		}
	}

	private static void load() {
		asked = true;
		Thread.ofPlatform().daemon().name("Flow scenery").start(() -> {
			try {
				BufferedImage picture = Files.exists(CHOSEN) ? ImageIO.read(CHOSEN.toFile()) : null;
				if (picture == null) {
					try (InputStream in = Backdrop.class.getResourceAsStream("/assets/flow/scene.jpg")) {
						picture = ImageIO.read(in);
					}
				}
				int w = picture.getWidth();
				int h = picture.getHeight();
				int[] rgb = picture.getRGB(0, 0, w, h, null, 0, w);
				NativeImage image = new NativeImage(w, h, false);
				for (int i = 0; i < rgb.length; i++) {
					image.setPixel(i % w, i / w, rgb[i] | 0xFF000000);
				}
				Minecraft mc = Minecraft.getInstance();
				mc.execute(() -> {
					mc.getTextureManager().register(ID, new Smooth(image));
					width = w;
					height = h;
				});
			} catch (IOException | RuntimeException e) {
				FlowClient.LOG.warn("Could not load the scenery", e);
			}
		});
	}

	/** Fills the screen with the scenery, moving a little with the pointer. */
	public static void draw(GuiGraphicsExtractor g, int w, int h, int mouseX, int mouseY) {
		if (!asked) {
			load();
		}
		g.fill(0, 0, w, h, Theme.get().deep());
		if (width == 0) {
			return;
		}
		float scale = Math.max(w / (float) width, h / (float) height) * 1.05f;
		float spareX = width * scale - w;
		float spareY = height * scale - h;
		g.pose().pushMatrix();
		g.pose().translate(-spareX * (0.35f + 0.3f * mouseX / w), -spareY * (0.35f + 0.3f * mouseY / h));
		g.pose().scale(scale, scale);
		g.blit(RenderPipelines.GUI_TEXTURED, ID, 0, 0, 0, 0, width, height, width, height, -1);
		g.pose().popMatrix();
	}

	/** Behind a menu: the scenery or the game, dimmed so the menu is easy to read. */
	public static void behindMenu(GuiGraphicsExtractor g, int w, int h, int mouseX, int mouseY) {
		if (Minecraft.getInstance().level == null) {
			draw(g, w, h, mouseX, mouseY);
		}
		if (Minecraft.getInstance().options.getMenuBackgroundBlurriness() >= 1) {
			g.blurBeforeThisStratum();
		}
		g.fill(0, 0, w, h, 0x70000000);
	}
}
