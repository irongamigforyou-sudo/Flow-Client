package dev.flowza.launcher.ui;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.image.WritableImage;
import javax.imageio.ImageIO;

/** Saves a picture of the window for checking the design, then quits. Used with --screenshot=file. */
final class Screenshot {
	private Screenshot() {
	}

	static void save(Scene scene, String file) {
		WritableImage shot = scene.snapshot(null);
		int w = (int) shot.getWidth();
		int h = (int) shot.getHeight();
		BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				image.setRGB(x, y, shot.getPixelReader().getArgb(x, y));
			}
		}
		try {
			ImageIO.write(image, "png", new File(file));
		} catch (IOException e) {
			e.printStackTrace();
		}
		Platform.exit();
	}
}