package dev.flowza.flow.phone;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.textures.GpuTexture;
import dev.flowza.flow.FlowClient;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

/** Turns what the player sees into small pictures for a call, and friends' pictures back into textures. */
public final class Camera {
	private static final ExecutorService CODEC = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "Flow camera");
		t.setDaemon(true);
		t.setPriority(Thread.MIN_PRIORITY);
		return t;
	});

	private boolean busy;
	private long next;
	private Runnable photoTaken;

	void takePhoto(Runnable done) {
		photoTaken = done;
	}

	/** Called on the render thread once the world is drawn and before any HUD or menu is. */
	public void worldDrawn(RenderTarget target) {
		Minecraft mc = Minecraft.getInstance();
		if (photoTaken != null) {
			Runnable done = photoTaken;
			photoTaken = null;
			Screenshot.grab(mc.gameDirectory, target, message -> mc.execute(done));
		}
		PhoneClient phone = FlowClient.phone();
		long now = System.nanoTime();
		if (phone == null || !phone.wantsPicture() || busy || now < next) {
			return;
		}
		next = now + 1_000_000_000L / FlowClient.CONFIG.videoFps;
		capture(target, phone);
	}

	private void capture(RenderTarget target, PhoneClient phone) {
		GpuTexture source = target.getColorTexture();
		if (source == null) {
			return;
		}
		int width = target.width;
		int height = target.height;
		int pixel = source.getFormat().blockSize();
		int outW = Math.min(FlowClient.CONFIG.videoWidth, width);
		int outH = Math.max(2, outW * height / width);
		busy = true;
		GpuBuffer buffer = RenderSystem.getDevice().createBuffer(() -> "Flow camera", 9, (long) width * height * pixel);
		RenderSystem.getDevice().createCommandEncoder().copyTextureToBuffer(source, buffer, 0L, () -> {
			int[] rgb = new int[outW * outH];
			// Reads only the pixels it needs, so sharing costs about the same at any window size.
			try (GpuBufferSlice.MappedView view = buffer.map(true, false)) {
				for (int y = 0; y < outH; y++) {
					int row = height - 1 - (y * 2 + 1) * height / (outH * 2);
					for (int x = 0; x < outW; x++) {
						int abgr = view.data().getInt(((x * 2 + 1) * width / (outW * 2) + row * width) * pixel);
						rgb[y * outW + x] = (abgr & 255) << 16 | abgr & 0xFF00 | abgr >> 16 & 255;
					}
				}
			} finally {
				buffer.close();
				busy = false;
			}
			CODEC.execute(() -> {
				byte[] jpeg = encode(rgb, outW, outH);
				if (jpeg != null) {
					phone.sendMedia(PhoneClient.VIDEO, jpeg, jpeg.length);
				}
			});
		}, 0);
	}

	private static byte[] encode(int[] rgb, int w, int h) {
		BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
		image.setRGB(0, 0, w, h, rgb, 0, w);
		ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
		ByteArrayOutputStream out = new ByteArrayOutputStream(24_000);
		try (var stream = ImageIO.createImageOutputStream(out)) {
			ImageWriteParam param = writer.getDefaultWriteParam();
			param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
			param.setCompressionQuality(0.6f);
			writer.setOutput(stream);
			writer.write(null, new IIOImage(image, null, null), param);
		} catch (IOException e) {
			FlowClient.LOG.debug("Could not pack a camera picture", e);
			return null;
		} finally {
			writer.dispose();
		}
		return out.toByteArray();
	}

	/** Unpacks a friend's picture off the render thread. Oversized or broken pictures are ignored. */
	static void decode(byte[] jpeg, Consumer<NativeImage> done) {
		CODEC.execute(() -> {
			Iterator<ImageReader> readers = ImageIO.getImageReadersByFormatName("jpeg");
			ImageReader reader = readers.next();
			try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(jpeg))) {
				reader.setInput(in);
				int w = reader.getWidth(0);
				int h = reader.getHeight(0);
				if (w < 1 || h < 1 || w > 640 || h > 640) {
					return;
				}
				int[] rgb = reader.read(0).getRGB(0, 0, w, h, null, 0, w);
				NativeImage image = new NativeImage(w, h, false);
				for (int i = 0; i < rgb.length; i++) {
					image.setPixel(i % w, i / w, rgb[i] | 0xFF000000);
				}
				done.accept(image);
			} catch (Exception e) {
				FlowClient.LOG.debug("Skipped an unreadable picture", e);
			} finally {
				reader.dispose();
			}
		});
	}
}