package dev.flowza.launcher.ui;

import static dev.flowza.launcher.ui.App.button;
import static dev.flowza.launcher.ui.App.label;

import dev.flowza.launcher.core.Cosmetic;
import java.io.IOException;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.ToggleButton;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.TilePane;
import javafx.scene.layout.VBox;

/** Try cosmetics on, buy them with coins and choose what to wear. */
final class ShopPage {
	private static final int ICON = 192;
	private static final Map<String, Image> ICONS = new ConcurrentHashMap<>();
	private static final ExecutorService THREAD = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "shop icons");
		t.setDaemon(true);
		return t;
	});
	private static boolean mine;
	private static Cosmetic.Type type;
	private static Cosmetic picked;

	private final App app;
	private final TilePane grid = new TilePane(12, 12);
	private final VBox about = new VBox(12);
	private final Person person;

	ShopPage(App app) {
		this.app = app;
		person = new Person(app, 24, () -> app.wardrobe.trying(picked)).zoomable();
	}

	/** Opens the shop with this one tried on. */
	static void open(App app, Cosmetic c) {
		mine = false;
		type = c.type;
		picked = c;
		app.show("Shop");
	}

	static Node icon(Cosmetic c, double size) {
		ImageView view = new ImageView();
		view.setFitWidth(size);
		view.setFitHeight(size);
		Image known = ICONS.get(c.id);
		if (known != null) {
			view.setImage(known);
		} else {
			THREAD.execute(() -> {
				int[] pixels = c.icon(ICON);
				Platform.runLater(() -> view.setImage(ICONS.computeIfAbsent(c.id, k -> {
					WritableImage made = new WritableImage(ICON, ICON);
					made.getPixelWriter().setPixels(0, 0, ICON, ICON, PixelFormat.getIntArgbInstance(), pixels, 0, ICON);
					return made;
				})));
			});
		}
		return view;
	}

	Node view() {
		app.wardrobe.reload();
		VBox.setVgrow(person, Priority.ALWAYS);
		VBox left = app.panel(person, about);
		left.setMinWidth(268);
		left.setPrefWidth(268);
		about.setMinHeight(150);

		HBox tabs = new HBox(App.gap(), App.segment(pick("Shop", !mine, () -> mine = false), pick("My items", mine, () -> mine = true)));
		tabs.getChildren().addFirst(label("Cosmetics", "title"));
		tabs.setAlignment(Pos.CENTER_LEFT);
		HBox kinds = new HBox(4, kind("All", null));
		for (Cosmetic.Type t : Cosmetic.Type.values()) {
			kinds.getChildren().add(kind(t.title, t));
		}
		ScrollPane scroll = new ScrollPane(grid);
		App.columns(grid, scroll, 4);
		grid.setPrefTileHeight(122 + app.settings.textSize * 2.7);
		VBox.setVgrow(scroll, Priority.ALWAYS);
		VBox right = app.sheet(tabs, kinds, scroll);
		HBox.setHgrow(right, Priority.ALWAYS);
		fill();
		about();
		return new HBox(24, left, right);
	}

	private ToggleButton pick(String text, boolean on, Runnable choose) {
		return App.pick(text, on, "part", () -> {
			choose.run();
			app.refresh();
		});
	}

	private Button kind(String text, Cosmetic.Type t) {
		return button(text, type == t ? "chip-on" : "chip", () -> {
			type = t;
			app.refresh();
		});
	}

	private void fill() {
		grid.getChildren().clear();
		Collection<Cosmetic> from = mine ? app.wardrobe.mine() : app.wardrobe.shop();
		List<Cosmetic> shown = from.stream().filter(c -> type == null || c.type == type).toList();
		if (shown.isEmpty()) {
			grid.getChildren().add(label("Nothing here yet.", "muted"));
		}
		for (Cosmetic c : shown) {
			grid.getChildren().add(card(c));
		}
	}

	private Button card(Cosmetic c) {
		boolean owned = app.wardrobe.owns(c);
		Label under = App.price(app.wardrobe.wears(c) && owned ? "Wearing" : owned ? "Yours" : "" + app.wardrobe.price(c), !owned);
		Label name = label(c.data.name, "strong");
		name.setWrapText(false);
		VBox box = new VBox(8, icon(c, 76), name, under);
		box.setAlignment(Pos.CENTER);
		Button b = button("", "good", () -> {
			// Clicking it again takes it off the preview.
			picked = picked == c ? null : c;
			grid.getChildren().forEach(n -> n.getStyleClass().remove("good-on"));
			if (picked != null) {
				((Button) grid.lookup("#" + c.id)).getStyleClass().add("good-on");
			}
			person.face(picked != null && (c.type == Cosmetic.Type.CAPE || c.type == Cosmetic.Type.WINGS || c.type == Cosmetic.Type.BACK) ? 205 : 24);
			about();
		});
		b.setId(c.id);
		b.setGraphic(box);
		b.setMinWidth(0);
		b.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
		b.setAccessibleText(c.data.name + ", " + under.getText());
		if (c == picked) {
			b.getStyleClass().add("good-on");
			person.face(c.type == Cosmetic.Type.CAPE || c.type == Cosmetic.Type.WINGS || c.type == Cosmetic.Type.BACK ? 205 : 24);
		}
		return b;
	}

	private void about() {
		about.getChildren().clear();
		if (picked == null) {
			about.getChildren().addAll(label("Your look", "heading"), label("Pick something to try it on. Drag to rotate and scroll to zoom.", "muted"),
				label("You can add your own capes and models in the game. Press K there.", "muted"));
			return;
		}
		Cosmetic c = picked;
		Label rarity = label(c.rarity.title(), "strong");
		rarity.setStyle("-fx-text-fill: " + c.rarity.color + ";");
		boolean owned = app.wardrobe.owns(c);
		int price = app.wardrobe.price(c);
		int missing = price - app.wardrobe.coins();
		Button act = owned ? button(app.wardrobe.wears(c) ? "Take off" : "Wear", app.wardrobe.wears(c) ? "quiet" : "act", () -> wear(c))
			: button(missing > 0 ? missing + " coins to go" : "Buy for " + price + " Coins", "act", () -> buy(c));
		act.setDisable(!owned && missing > 0);
		act.setMaxWidth(Double.MAX_VALUE);
		about.getChildren().addAll(label(c.data.name, "heading"), rarity, act);
		if (c.type == Cosmetic.Type.AURA) {
			about.getChildren().add(label("Auras move around you in the game.", "muted"));
		}
	}

	private void buy(Cosmetic c) {
		try {
			if (app.wardrobe.buy(c)) {
				app.wardrobe.wear(c, true);
				app.say(c.data.name + " is yours, and you're wearing it.");
			}
		} catch (IOException e) {
			app.say("Couldn't save that. " + e.getMessage());
		}
		changed();
	}

	private void wear(Cosmetic c) {
		try {
			app.wardrobe.wear(c, !app.wardrobe.wears(c));
		} catch (IOException e) {
			app.say("Couldn't save that. " + e.getMessage());
		}
		changed();
	}

	private void changed() {
		app.header();
		fill();
		about();
	}
}
