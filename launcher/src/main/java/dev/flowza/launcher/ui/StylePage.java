package dev.flowza.launcher.ui;

import static dev.flowza.launcher.ui.App.button;
import static dev.flowza.launcher.ui.App.label;

import dev.flowza.launcher.core.Profile;
import dev.flowza.launcher.core.Settings;
import java.io.File;
import java.io.IOException;
import java.util.function.DoubleConsumer;
import javafx.geometry.Pos;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ColorPicker;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Slider;
import javafx.scene.image.Image;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Rectangle;
import javafx.stage.FileChooser;

/** Every part of how the launcher looks. The theme also carries into the game. */
final class StylePage {
	private final App app;
	private final Settings s;

	StylePage(App app) {
		this.app = app;
		this.s = app.settings;
	}

	Node view() {
		HBox themes = new HBox(16);
		for (int i = 0; i < Palette.ALL.length; i++) {
			Palette p = Palette.ALL[i];
			int index = i;
			Button b = button(p.name(), "theme", () -> {
				s.theme = index;
				s.accent = "";
				changed();
				app.refresh();
			});
			b.setGraphic(sample(p));
			b.setMaxWidth(Double.MAX_VALUE);
			b.setPrefWidth(160);
			HBox.setHgrow(b, Priority.ALWAYS);
			if (i == s.theme) {
				b.getStyleClass().add("theme-on");
			}
			themes.getChildren().add(b);
		}

		ColorPicker accent = new ColorPicker(Palette.of(s).accent());
		accent.setOnAction(e -> {
			s.accent = Palette.hex(accent.getValue());
			changed();
		});
		HBox accentRow = row("Accent", accent, button("Use the theme's", "quiet", () -> {
			s.accent = "";
			changed();
			app.refresh();
		}));

		VBox look = card("Look", accentRow,
			slider("Corners", 0, 26, s.corners, v -> s.corners = Math.round(v)),
			slider("Text size", 12, 17, s.textSize, v -> s.textSize = Math.round(v)));
		ScrollPane scroll = new ScrollPane(new VBox(16, themes, scenery(), look,
			label("Your theme follows you into Minecraft. The HUD, menus and phone are changed there, with Right Shift.", "muted")));
		scroll.setFitToWidth(true);
		VBox.setVgrow(scroll, Priority.ALWAYS);
		return app.sheet(label("Make it yours", "title"), scroll);
	}

	/** The picture behind the current profile on the home page. */
	private VBox scenery() {
		Profile p = app.profile;
		HBox scenes = new HBox(6);
		Image now = Scenery.of(p);
		for (int i = 0; i < Scenery.SCENES; i++) {
			int scene = i;
			Button b = thumbnail(Scenery.scene(i), Scenery.scene(i) == now, () -> {
				p.scene = scene;
				p.picture = "";
				saveProfile();
			});
			b.setAccessibleText("Scene " + (i + 1));
			scenes.getChildren().add(b);
		}
		Button own = button("Use my own picture", "quiet", () -> {
			FileChooser chooser = new FileChooser();
			chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Pictures", "*.png", "*.jpg", "*.jpeg", "*.gif"));
			File file = chooser.showOpenDialog(app.stage());
			if (file != null) {
				p.picture = file.getAbsolutePath();
				saveProfile();
			}
		});
		return card("Scenery for " + p.name, scenes, own);
	}

	private void saveProfile() {
		try {
			app.profile.save();
		} catch (IOException e) {
			app.say("Couldn't save the profile.");
		}
		app.refresh();
	}

	private static Button thumbnail(Image image, boolean on, Runnable choose) {
		Button b = button("", on ? "thumb-on" : "thumb", choose);
		b.setGraphic(Scenery.small(image, 88, 58, 8));
		return b;
	}

	/** The theme's colors as a small window with the logo's o in it. */
	private static Node sample(Palette p) {
		Rectangle back = new Rectangle(136, 74, p.deep());
		back.setArcWidth(18);
		back.setArcHeight(18);
		Rectangle panel = new Rectangle(12, 14, 70, 46);
		panel.setFill(p.panel());
		panel.setArcWidth(12);
		panel.setArcHeight(12);
		Rectangle key = new Rectangle(20, 40, 34, 11);
		key.setFill(p.key());
		key.setArcWidth(8);
		key.setArcHeight(8);
		Rectangle line = new Rectangle(20, 23, 48, 6);
		line.setFill(p.text());
		line.setArcWidth(6);
		line.setArcHeight(6);
		Circle ring = new Circle(110, 37, 16, p.accent());
		ring.setStroke(p.text());
		ring.setStrokeWidth(5);
		return new Group(back, panel, key, line, ring);
	}

	private void changed() {
		app.restyle();
		s.save();
	}

	private static VBox card(String title, Node... controls) {
		VBox box = new VBox(18, label(title, "heading"));
		box.getChildren().addAll(controls);
		box.getStyleClass().add("block");
		return box;
	}

	private static HBox row(String text, Node... controls) {
		Label l = label(text, "strong");
		l.setMinWidth(88);
		HBox box = new HBox(12, l);
		box.getChildren().addAll(controls);
		box.setAlignment(Pos.CENTER_LEFT);
		return box;
	}

	private HBox slider(String text, double min, double max, double value, DoubleConsumer set) {
		Slider slider = new Slider(min, max, value);
		HBox.setHgrow(slider, Priority.ALWAYS);
		slider.setAccessibleText(text);
		slider.valueProperty().addListener((o, was, is) -> {
			set.accept(is.doubleValue());
			app.restyle();
		});
		slider.valueChangingProperty().addListener((o, was, is) -> {
			if (!is) {
				s.save();
			}
		});
		return row(text, slider);
	}
}
