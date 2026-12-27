package dev.flowza.launcher.ui;

import dev.flowza.launcher.core.Profile;
import java.io.File;
import java.util.HashMap;
import java.util.Map;
import javafx.geometry.Rectangle2D;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.shape.Rectangle;

/** The pictures that profiles have. */
final class Scenery {
	static final int SCENES = 8;
	private static final Map<String, Image> PICTURES = new HashMap<>();

	private Scenery() {
	}

	static Image of(Profile p) {
		if (!p.picture.isEmpty() && new File(p.picture).isFile()) {
			Image own = PICTURES.computeIfAbsent(p.picture, f -> new Image(new File(f).toURI().toString(), 1680, 0, true, true));
			if (!own.isError()) {
				return own;
			}
		}
		return scene(p.sceneNumber());
	}

	static Image scene(int number) {
		return PICTURES.computeIfAbsent("scene " + Math.floorMod(number, SCENES),
			k -> new Image(Scenery.class.getResourceAsStream("/scenes/" + Math.floorMod(number, SCENES) + ".jpg")));
	}

	/** A small picture with round corners. */
	static ImageView small(Image image, double w, double h, double corner) {
		ImageView view = new ImageView(image);
		cover(view, w, h);
		Rectangle clip = new Rectangle(w, h);
		clip.setArcWidth(corner * 2);
		clip.setArcHeight(corner * 2);
		view.setClip(clip);
		return view;
	}

	/** Fills the area with the middle of the picture. */
	static void cover(ImageView view, double w, double h) {
		Image image = view.getImage();
		double scale = Math.max(w / image.getWidth(), h / image.getHeight());
		double sw = w / scale;
		double sh = h / scale;
		view.setViewport(new Rectangle2D((image.getWidth() - sw) / 2, (image.getHeight() - sh) * 0.45, sw, sh));
		view.setFitWidth(w);
		view.setFitHeight(h);
	}
}
