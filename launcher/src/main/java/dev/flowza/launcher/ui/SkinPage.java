package dev.flowza.launcher.ui;

import static dev.flowza.launcher.ui.App.button;
import static dev.flowza.launcher.ui.App.label;

import dev.flowza.launcher.core.Account;
import dev.flowza.launcher.core.Cosmetic;
import dev.flowza.launcher.core.Game;
import dev.flowza.launcher.core.Skin;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.TilePane;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;

/** Your player: the skins you keep, the shape of the arms and what you wear. */
final class SkinPage {
	private final App app;

	SkinPage(App app) {
		this.app = app;
	}

	Node view() {
		app.wardrobe.reload();
		Person person = new Person(app, 24, app.wardrobe::worn).zoomable();
		VBox.setVgrow(person, Priority.ALWAYS);
		VBox left = app.panel(person);
		left.setMinWidth(300);
		left.setPrefWidth(300);

		TilePane skins = new TilePane(16, 16);
		for (Path file : Skin.kept()) {
			skins.getChildren().add(tile(file));
		}
		HBox arms = new HBox(12, label("Arms", "strong"), arms("Classic", false), arms("Slim", true));
		arms.setAlignment(Pos.CENTER_LEFT);
		Button use = button("Use in Minecraft", "act", this::upload);
		Button add = button("Add a skin", "quiet", this::add);
		Region gap = new Region();
		HBox.setHgrow(gap, Priority.ALWAYS);
		HBox bar = new HBox(14, arms, gap, add, use);
		bar.setAlignment(Pos.CENTER_LEFT);
		VBox looks = new VBox(20, label("Skins", "heading"), skins.getChildren().isEmpty()
			? label("Add a skin file, or drop one on this window.", "muted") : skins, bar);
		looks.getStyleClass().add("block");

		VBox worn = new VBox(16, label("Wearing", "heading"));
		List<Cosmetic> on = app.wardrobe.worn();
		if (on.isEmpty()) {
			worn.getChildren().add(label("No cosmetics yet.", "muted"));
		}
		for (Cosmetic c : on) {
			Label name = label(c.data.name, "strong");
			Region space = new Region();
			HBox.setHgrow(space, Priority.ALWAYS);
			HBox row = new HBox(16, ShopPage.icon(c, 44), new VBox(4, name, label(c.type.title, "muted")), space, button("Take off", "quiet", () -> takeOff(c)));
			row.setAlignment(Pos.CENTER_LEFT);
			worn.getChildren().add(row);
		}
		worn.getChildren().add(button("Open the shop", "quiet", () -> app.show("Shop")));
		worn.getStyleClass().add("block");

		ScrollPane scroll = new ScrollPane(new VBox(16, looks, worn));
		scroll.setFitToWidth(true);
		VBox.setVgrow(scroll, Priority.ALWAYS);
		VBox right = app.sheet(label("Your skin", "title"), scroll);
		HBox.setHgrow(right, Priority.ALWAYS);
		HBox page = new HBox(24, left, right);
		page.setOnDragOver(e -> {
			if (e.getDragboard().hasFiles()) {
				e.acceptTransferModes(TransferMode.COPY);
			}
		});
		page.setOnDragDropped(e -> e.getDragboard().getFiles().forEach(this::keep));
		return page;
	}

	private Button tile(Path file) {
		ImageView view = new ImageView();
		view.setFitWidth(84);
		view.setFitHeight(120);
		try {
			int[] pixels = Skin.read(file).figure.draw(List.of(), 24, 8, 0, 168, 240, 6.4f);
			WritableImage made = new WritableImage(168, 240);
			made.getPixelWriter().setPixels(0, 0, 168, 240, PixelFormat.getIntArgbInstance(), pixels, 0, 168);
			view.setImage(made);
		} catch (IOException e) {
			System.err.println("Could not draw " + file + ": " + e);
		}
		String name = Skin.name(file);
		Button b = button(name, "good", () -> change(file));
		b.setGraphic(view);
		b.setContentDisplay(javafx.scene.control.ContentDisplay.TOP);
		b.setPrefWidth(118);
		b.setMinWidth(118);
		if (Skin.chosen(file, app.skin)) {
			b.getStyleClass().add("good-on");
		}
		return b;
	}

	private Button arms(String text, boolean slim) {
		return button(text, app.skin.slim == slim ? "chip-on" : "chip", () -> {
			try {
				app.skin = app.skin.use(slim);
			} catch (IOException e) {
				app.say("Couldn't save that. " + e.getMessage());
			}
			app.refresh();
		});
	}

	private void change(Path file) {
		try {
			Skin read = Skin.read(file);
			app.skin = read.use(read.slim);
		} catch (IOException e) {
			app.say("Couldn't read that skin.");
		}
		app.refresh();
	}

	private void add() {
		FileChooser chooser = new FileChooser();
		chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Minecraft skin", "*.png"));
		File file = chooser.showOpenDialog(app.stage());
		if (file != null) {
			keep(file);
		}
	}

	private void keep(File file) {
		try {
			change(Skin.keepFile(file.toPath()));
		} catch (IOException e) {
			app.say(e.getMessage());
		}
	}

	/** Puts the skin on the Minecraft account, so every server shows it. */
	private void upload() {
		if (app.session == null) {
			app.say(app.settings.microsoftAppId.isBlank() ? "Your launcher uses this skin now. For your Minecraft account, change it in the Modrinth App or on minecraft.net."
				: "Your launcher uses this skin now. Sign in to put it on your Minecraft account too.");
			return;
		}
		app.work(() -> {
			Game.Session fresh = Account.resume(app.settings.microsoftAppId);
			if (fresh == null) {
				throw new IOException("Your sign-in has expired. Please sign in again.");
			}
			app.skin.upload(fresh.token());
			return null;
		}, x -> {
			app.say("Your Minecraft account has this skin now. Rejoin a server to see it there.");
		}, () -> { });
	}

	private void takeOff(Cosmetic c) {
		try {
			app.wardrobe.wear(c, false);
		} catch (IOException e) {
			app.say("Couldn't save that. " + e.getMessage());
		}
		app.refresh();
	}
}
