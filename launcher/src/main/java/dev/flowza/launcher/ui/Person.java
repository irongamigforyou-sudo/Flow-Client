package dev.flowza.launcher.ui;

import dev.flowza.launcher.core.Cosmetic;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
import javafx.animation.AnimationTimer;
import javafx.application.Platform;
import javafx.scene.Cursor;
import javafx.scene.control.Button;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;

/** The player in what they wear. Drag to turn them around and tilt them, scroll to zoom. */
final class Person extends Region {
	private static final ExecutorService THREAD = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "person");
		t.setDaemon(true);
		return t;
	});

	private static final double LEVEL = 8;

	private final App app;
	private final Supplier<List<Cosmetic>> worn;
	private final ImageView view = new ImageView();
	private WritableImage image;
	private double yaw;
	private double wanted;
	private double grabbed;
	private double grabbedY;
	private double zoom = 1;
	private double zoomTo = 1;
	/** How far they are tilted toward the viewer. */
	private double tilt = LEVEL;
	private double tiltTo = LEVEL;
	private HBox tools;
	private boolean busy;
	private long last;
	private final AnimationTimer timer = new AnimationTimer() {
		@Override
		public void handle(long now) {
			if (!busy && now - last > 40_000_000L && app.awake()) {
				last = now;
				draw(now / 5e7);
			}
		}
	};

	Person(App app, double yaw, Supplier<List<Cosmetic>> worn) {
		this.app = app;
		this.worn = worn;
		this.yaw = wanted = yaw;
		view.setMouseTransparent(true);
		getChildren().add(view);
		setCursor(Cursor.OPEN_HAND);
		setOnMousePressed(e -> {
			grabbed = e.getX();
			grabbedY = e.getY();
		});
		setOnMouseDragged(e -> {
			wanted += (e.getX() - grabbed) * 0.8;
			tiltTo = Math.clamp(tiltTo + (e.getY() - grabbedY) * 0.5, -60, 60);
			grabbed = e.getX();
			grabbedY = e.getY();
		});
		// Only the page that is showing keeps drawing.
		sceneProperty().addListener((o, was, is) -> {
			if (is != null) {
				timer.start();
			} else {
				timer.stop();
			}
		});
	}

	/** Adds zooming, with buttons for it in the corner. */
	Person zoomable() {
		double front = yaw;
		tools = new HBox(10, App.button("-", "tool", () -> zoom(1 / 1.25)), App.button("+", "tool", () -> zoom(1.25)), App.button("Reset", "tool", () -> {
			zoomTo = 1;
			tiltTo = LEVEL;
			face(front);
		}));
		((Button) tools.getChildren().get(0)).setAccessibleText("Zoom out");
		((Button) tools.getChildren().get(1)).setAccessibleText("Zoom in");
		getChildren().add(tools);
		setOnScroll(e -> {
			zoom(e.getDeltaY() > 0 ? 1.12 : 1 / 1.12);
			e.consume();
		});
		return this;
	}

	private void zoom(double by) {
		zoomTo = Math.clamp(zoomTo * by, 0.5, 4);
	}

	@Override
	protected void layoutChildren() {
		if (tools != null) {
			tools.autosize();
			tools.relocate((getWidth() - tools.getWidth()) / 2, getHeight() - tools.getHeight());
		}
	}

	void face(double yaw) {
		// The short way around.
		wanted = this.yaw + Math.IEEEremainder(yaw - this.yaw, 360);
	}

	private void draw(double ticks) {
		double dots = getScene().getWindow().getOutputScaleX();
		int w = (int) Math.round(getWidth() * dots);
		int h = (int) Math.round(getHeight() * dots);
		if (w < 10 || h < 10) {
			return;
		}
		busy = true;
		yaw += (wanted - yaw) * 0.35;
		double turn = yaw;
		zoom += (zoomTo - zoom) * 0.35;
		tilt += (tiltTo - tilt) * 0.35;
		double lean = tilt;
		// Room above the head for tall hats and at the sides for wings.
		// Spread wings are wider than a player.
		boolean wings = worn.get().stream().anyMatch(c -> c.type == Cosmetic.Type.WINGS);
		float scale = (float) (Math.min(h / 43.0, w / (wings ? 49.0 : 36.0)) * zoom);
		List<Cosmetic> wearing = worn.get();
		var figure = app.skin.figure;
		THREAD.execute(() -> {
			int[] pixels = null;
			try {
				pixels = figure.draw(wearing, turn, lean, ticks, w, h, scale);
			} catch (RuntimeException e) {
				e.printStackTrace();
			}
			int[] done = pixels;
			Platform.runLater(() -> {
				busy = false;
				if (done == null) {
					return;
				}
				if (image == null || image.getWidth() != w || image.getHeight() != h) {
					image = new WritableImage(w, h);
					view.setImage(image);
				}
				view.setFitWidth(w / dots);
				view.setFitHeight(h / dots);
				image.getPixelWriter().setPixels(0, 0, w, h, PixelFormat.getIntArgbInstance(), done, 0, w);
			});
		});
	}
}
