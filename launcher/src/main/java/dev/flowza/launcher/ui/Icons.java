package dev.flowza.launcher.ui;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.function.Consumer;
import javafx.application.Platform;
import javafx.scene.image.Image;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import javax.imageio.ImageIO;

/** Loads mod icons in the background and keeps them, scaled down, for as long as the launcher is open. */
final class Icons {
	private static final int SIZE = 88;
	private static final int MOST_BYTES = 4 << 20;
	private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
	private static final Map<String, Image> LOADED = new ConcurrentHashMap<>();
	private static final Semaphore SLOTS = new Semaphore(6);

	private Icons() {
	}

	/** An icon that can't be loaded is skipped, and its row keeps the letter tile. */
	static void load(String url, Consumer<Image> done) {
		Image known = LOADED.get(url);
		if (known != null) {
			done.accept(known);
			return;
		}
		Thread.ofVirtual().start(() -> {
			try {
				SLOTS.acquire();
				try {
					Image image = LOADED.get(url);
					if (image == null) {
						image = fetch(url);
						if (image == null) {
							return;
						}
						LOADED.put(url, image);
					}
					Image ready = image;
					Platform.runLater(() -> done.accept(ready));
				} finally {
					SLOTS.release();
				}
			} catch (Exception e) {
				System.err.println("No icon from " + url + ": " + e);
			}
		});
	}

	private static Image fetch(String url) throws Exception {
		HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(20)).build();
		byte[] bytes;
		try (InputStream in = HTTP.send(request, HttpResponse.BodyHandlers.ofInputStream()).body()) {
			bytes = in.readNBytes(MOST_BYTES);
		}
		BufferedImage source = ImageIO.read(new ByteArrayInputStream(bytes));
		if (source == null) {
			return null;
		}
		double scale = Math.min((double) SIZE / source.getWidth(), (double) SIZE / source.getHeight());
		int w = Math.max(1, (int) (source.getWidth() * scale));
		int h = Math.max(1, (int) (source.getHeight() * scale));
		BufferedImage small = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = small.createGraphics();
		// Pixel art icons stay sharp when they are enlarged.
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, scale > 1
			? RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR : RenderingHints.VALUE_INTERPOLATION_BICUBIC);
		g.drawImage(source, (SIZE - w) / 2, (SIZE - h) / 2, w, h, null);
		g.dispose();
		WritableImage image = new WritableImage(SIZE, SIZE);
		image.getPixelWriter().setPixels(0, 0, SIZE, SIZE, PixelFormat.getIntArgbInstance(), small.getRGB(0, 0, SIZE, SIZE, null, 0, SIZE), 0, SIZE);
		return image;
	}
}
