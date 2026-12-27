package dev.flowza.launcher.ui;

import dev.flowza.launcher.core.Profile;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Rectangle;

/** The chosen profile: its picture, its name and the play button. */
final class Hero extends StackPane {
	private final App app;
	private final ImageView picture = new ImageView();
	private final Label name = App.label("", "hero-name");
	private final Label under = App.label("", "hero-under");
	private final Button play;
	private final Rectangle frame = new Rectangle();
	private final Region bar = new Region();
	private double share;

	Hero(App app, Runnable start) {
		this.app = app;
		play = App.button("Play", "play", start);
		play.setGraphic(Glyph.PLAY.icon(18));
		name.setWrapText(false);
		under.setWrapText(false);
		picture.setManaged(false);
		Region shade = new Region();
		shade.getStyleClass().add("hero-shade");
		VBox text = new VBox(2, name, under);
		text.setAlignment(Pos.BOTTOM_LEFT);
		text.setMinWidth(0);
		HBox.setHgrow(text, Priority.ALWAYS);
		HBox low = new HBox(20, text, play);
		low.setAlignment(Pos.BOTTOM_LEFT);
		low.getStyleClass().add("hero-low");
		bar.getStyleClass().add("hero-bar");
		bar.setMaxHeight(4);
		StackPane.setAlignment(bar, Pos.BOTTOM_LEFT);
		getChildren().addAll(picture, shade, low, bar);
		frame.widthProperty().bind(widthProperty());
		frame.heightProperty().bind(heightProperty());
		setClip(frame);
		setMinHeight(240);
	}

	private static String mods(Profile p) {
		long n = p.items.stream().filter(i -> i.folder.equals("mods")).count();
		return n == 1 ? "1 mod" : n + " mods";
	}

	void restyle(double corner) {
		frame.setArcWidth(corner * 2);
		frame.setArcHeight(corner * 2);
	}

	/** A share below zero is a step of unknown length. */
	void progress(String what, double done) {
		share = done < 0 ? Math.max(share, 0.03) : done;
		under.setText(what);
		play.setText(done < 0 ? "Working" : Math.round(done * 100) + "%");
		requestLayout();
	}

	void update() {
		picture.setImage(Scenery.of(app.profile));
		name.setText(app.profile.name);
		if (!app.working) {
			share = 0;
			under.setText("Minecraft " + app.profile.minecraft + ", " + mods(app.profile));
			play.setText("Play");
		}
		requestLayout();
	}

	@Override
	protected void layoutChildren() {
		if (picture.getImage() != null && getWidth() > 0) {
			Scenery.cover(picture, getWidth(), getHeight());
		}
		bar.setMaxWidth(getWidth() * share);
		super.layoutChildren();
	}
}
