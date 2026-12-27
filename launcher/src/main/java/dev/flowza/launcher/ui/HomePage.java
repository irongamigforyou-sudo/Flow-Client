package dev.flowza.launcher.ui;

import static dev.flowza.launcher.ui.App.button;
import static dev.flowza.launcher.ui.App.label;

import dev.flowza.launcher.core.Account;
import dev.flowza.launcher.core.Cosmetic;
import dev.flowza.launcher.core.Game;
import dev.flowza.launcher.core.Modrinth;
import dev.flowza.launcher.core.ModrinthApp;
import dev.flowza.launcher.core.PackExport;
import dev.flowza.launcher.core.Profile;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;

/** Home: the profile you play, your player, today's shop and mods to add. */
final class HomePage {
	private final App app;
	private final Hero hero;
	private final VBox view;
	private final HBox shelf = new HBox(12);
	private final VBox popular = new VBox(12);
	private final HBox news = new HBox(12);
	private String popularFor = "";

	HomePage(App app) {
		this.app = app;
		hero = new Hero(app, this::play);

		VBox.setVgrow(shelf, Priority.ALWAYS);
		shelf.setAlignment(Pos.CENTER);
		VBox left = app.panel(head("Today in the shop", "Shop"), shelf);

		VBox right = app.panel(head("Popular on Modrinth", "Mods"), popular);

		GridPane low = new GridPane();
		low.setHgap(16);
		for (double share : new double[] {55, 45}) {
			var column = new javafx.scene.layout.ColumnConstraints();
			column.setPercentWidth(share);
			low.getColumnConstraints().add(column);
		}
		low.add(left, 0, 0);
		low.add(right, 1, 0);
		var row = new javafx.scene.layout.RowConstraints(236);
		low.getRowConstraints().add(row);
		news.getStyleClass().add("panel");
		news.setAlignment(Pos.CENTER_LEFT);
		Person person = new Person(app, 24, app.wardrobe::worn);
		VBox.setVgrow(person, Priority.ALWAYS);
		Button skin = button("Skin", "quiet", () -> app.show("Skin"));
		Button shopping = button("Cosmetics", "quiet", () -> app.show("Shop"));
		skin.setMaxWidth(Double.MAX_VALUE);
		HBox.setHgrow(skin, Priority.ALWAYS);
		VBox player = app.panel(person, new HBox(8, skin, shopping));
		player.setMinWidth(248);
		player.setPrefWidth(248);
		HBox high = new HBox(16, hero, player);
		HBox.setHgrow(hero, Priority.ALWAYS);
		VBox.setVgrow(high, Priority.ALWAYS);
		view = new VBox(16, high, news, low);
	}

	private HBox head(String title, String page) {
		Region gap = new Region();
		HBox.setHgrow(gap, Priority.ALWAYS);
		HBox box = new HBox(label(title, "heading"), gap, button("See all", "link", () -> app.show(page)));
		box.setAlignment(Pos.CENTER_LEFT);
		return box;
	}

	Node view() {
		update();
		news();
		shop();
		popular();
		return view;
	}

	void restyle() {
		hero.restyle(app.settings.corners * 0.9);
	}

	void progress(String what, double share) {
		hero.progress(what, share);
	}

	void update() {
		hero.update();
		app.header();
	}

	/** The newest thing the owner posted, for two weeks. */
	private void news() {
		var newest = app.wardrobe.news().stream().findFirst().filter(n -> System.currentTimeMillis() - n.time() < 14 * 86_400_000L);
		news.setVisible(newest.isPresent());
		news.setManaged(newest.isPresent());
		newest.ifPresent(n -> {
			Label text = label(n.text().replace('\n', ' '), "muted");
			text.setWrapText(false);
			text.setMinWidth(0);
			Label title = label(n.title(), "strong");
			title.setMinWidth(Region.USE_PREF_SIZE);
			news.getChildren().setAll(title, text);
		});
	}

	private void shop() {
		shelf.getChildren().clear();
		for (Cosmetic c : app.wardrobe.today()) {
			Label price = App.price(app.wardrobe.owns(c) ? "Yours" : "" + app.wardrobe.price(c), !app.wardrobe.owns(c));
			VBox text = new VBox(4, label(c.data.name, "strong"), price);
			text.setAlignment(Pos.CENTER);
			VBox item = new VBox(6, ShopPage.icon(c, 76), text);
			item.setAlignment(Pos.BOTTOM_CENTER);
			Button b = button("", "shelf", () -> ShopPage.open(app, c));
			b.setGraphic(item);
			b.setAccessibleText(c.data.name + ", " + price.getText());
			b.setMaxWidth(Double.MAX_VALUE);
			b.setPrefWidth(150);
			b.setMinWidth(0);
			HBox.setHgrow(b, Priority.ALWAYS);
			shelf.getChildren().add(b);
		}
	}

	private void popular() {
		String version = app.profile.minecraft;
		if (!popularFor.equals(version)) {
			popularFor = version;
			popular.getChildren().setAll(label("Looking...", "muted"));
		}
		app.work(() -> Modrinth.search("", Modrinth.Kind.MOD, version, 0), hits -> {
			popular.getChildren().clear();
			// Leave out what the profile already has, so there is always something new here.
			hits.stream().filter(h -> app.profile.find(h.id()) == null).limit(3).forEach(h -> {
				Label title = label(h.title(), "strong");
				title.setWrapText(false);
				title.setMinWidth(0);
				title.setMaxWidth(Double.MAX_VALUE);
				HBox.setHgrow(title, Priority.ALWAYS);
				Button add = ModsPage.add(app, h, Modrinth.Kind.MOD);
				HBox row = new HBox(12, ModsPage.picture(h.icon(), h.title(), 40), title, add);
				row.setAlignment(Pos.CENTER_LEFT);
				popular.getChildren().add(row);
			});
		}, () -> popularFor = "");
	}

	void signIn() {
		app.work(() -> Account.signIn(app.settings.microsoftAppId, code -> Platform.runLater(() ->
			app.ask(label("Sign in with Microsoft", "title"), label("Type this code on Microsoft's page. Flow never sees your password.", "muted"),
				label(code.code(), "code"), button("Copy code and open the page", "act", () -> {
					app.copy(code.code());
					app.open(code.page());
				})))), s -> {
			app.session = s;
			app.ask();
			app.loadSkin();
			update();
			app.say("Welcome, " + s.name());
		}, app::ask);
	}

	void signOut() {
		app.work(() -> {
			Account.signOut();
			return null;
		}, x -> {
			app.session = null;
			app.loadSkin();
			update();
		}, () -> { });
	}

	void export() {
		FileChooser chooser = new FileChooser();
		chooser.setInitialFileName("Flow Client - " + app.profile.name + ".mrpack");
		chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Modrinth pack", "*.mrpack"));
		File file = chooser.showSaveDialog(app.stage());
		if (file != null) {
			Profile p = app.profile;
			app.change(progress -> {
				PackExport.write(p, app.settings, file.toPath(), progress);
				return null;
			}, x -> {
				app.say("Saved. Open it with the Modrinth App to play.");
			});
		}
	}

	private void play() {
		if (app.working) {
			app.say("Flow is still busy with your mods. Press Play again in a moment.");
			return;
		}
		// Somebody who never signed in here plays with the account in the Modrinth App.
		if (app.session == null && Account.saved()) {
			app.say("Sign in with Microsoft again to play. Click your name at the bottom left.");
			return;
		}
		Profile p = app.profile;
		String join = p.server.strip();
		if (!join.isEmpty() && !join.matches("[\\w.\\-\\[\\]:]+")) {
			app.say("The server address in Settings doesn't look right.");
			return;
		}
		if (app.session == null) {
			throughModrinth(p, join.isEmpty() ? null : join);
			return;
		}
		app.change(progress -> {
			// Sign-ins last about a day, so take a fresh one before each start.
			Game.Session fresh = Account.resume(app.settings.microsoftAppId);
			if (fresh == null) {
				throw new java.io.IOException("Your sign-in has expired. Please sign in again.");
			}
			List<String> command = Game.prepare(p, app.settings, fresh, join.isEmpty() ? null : join, progress);
			return Game.start(p, command);
		}, game -> {
			app.playing(true);
			app.work(game::waitFor, code -> {
				app.playing(false);
				app.wardrobe.reload();
				app.refresh();
				if (code != 0) {
					app.say("Minecraft closed with a problem. The details are in " + lastLog(p));
				}
			}, () -> app.playing(false));
		});
	}

	/** Uses the account in the Modrinth App: the first time it gets Flow's pack, after that it starts it. */
	private void throughModrinth(Profile p, String join) {
		if (ModrinthApp.app() == null) {
			addAccount();
			return;
		}
		app.work(() -> java.util.Optional.ofNullable(ModrinthApp.find(p, app.settings)), found -> {
			if (found.isEmpty()) {
				addAccount();
			} else if (found.get().current()) {
				start(found.get(), join);
			} else {
				app.ask(label("This profile has changed", "title"),
					label("The copy in the Modrinth App doesn't have your newest mods or Flow update yet. Installing it again makes a new copy there. Your old copy stays, with its worlds.", "muted"),
					button("Install the new copy", "act", () -> install(p)),
					button("Play the old copy", "quiet", () -> {
						app.ask();
						start(found.get(), join);
					}));
			}
		}, () -> { });
	}

	private void start(ModrinthApp.Found pack, String join) {
		app.work(() -> {
			ModrinthApp.launch(pack, join);
			return null;
		}, x -> {
			app.say("Starting in the Modrinth App.");
		}, () -> { });
	}

	/** Explains how the account gets here without signing in to Flow itself. */
	void addAccount() {
		if (ModrinthApp.app() == null) {
			app.ask(label("Add your account", "title"),
				label("Flow uses the Minecraft account from the Modrinth App. Install it, sign in there, then come back and press Play.", "muted"),
				button("Get the Modrinth App", "act", () -> app.open("https://modrinth.com/app")));
			return;
		}
		Profile p = app.profile;
		app.ask(label("Add your account", "title"),
			label("Flow uses the Minecraft account you are signed in to in the Modrinth App. Flow never sees your password.", "muted"),
			label("1. Flow opens its pack there. If it asks about flow-client.jar, install it: that is Flow's own mod.\n2. When it is done, come back here and press Play.", "muted"),
			button("Open it in the Modrinth App", "act", () -> install(p)));
	}

	private void install(Profile p) {
		app.ask();
		app.change(progress -> {
			ModrinthApp.install(p, app.settings, progress);
			return null;
		}, x -> {
			app.say("Finish installing in the Modrinth App, then press Play here.");
		});
	}

	private static String lastLog(Profile p) {
		Path crash = p.dir().resolve("crash-reports");
		return Files.isDirectory(crash) ? crash.toString() : p.dir().resolve("logs/launcher.log").toString();
	}
}
