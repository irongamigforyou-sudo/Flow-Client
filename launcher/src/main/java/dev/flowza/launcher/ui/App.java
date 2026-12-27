package dev.flowza.launcher.ui;

import dev.flowza.launcher.core.Account;
import dev.flowza.launcher.core.Game;
import dev.flowza.launcher.core.ModrinthApp;
import dev.flowza.launcher.core.Net;
import dev.flowza.launcher.core.Profile;
import dev.flowza.launcher.core.Settings;
import dev.flowza.launcher.core.Skin;
import dev.flowza.launcher.core.HomeServer;
import dev.flowza.launcher.core.Wardrobe;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import javafx.animation.FadeTransition;
import javafx.animation.PauseTransition;
import javafx.animation.SequentialTransition;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.Side;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextInputControl;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.TilePane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Rectangle;
import javafx.scene.text.Font;
import javafx.stage.Stage;
import javafx.util.Duration;

/** The launcher window: the pages, your profiles and who is playing on the left, with the current page next to them. */
public final class App extends Application {
	private static final String[] PAGES = {"Home", "Mods", "Shop", "Skin", "Import", "Style", "Settings"};
	final Settings settings = Settings.load();
	final Wardrobe wardrobe = new Wardrobe();
	Skin skin;
	Profile profile;
	List<Profile> profiles = new ArrayList<>();
	Game.Session session;
	boolean working;
	/** Jobs that start by themselves once the one before them is done. */
	private final java.util.ArrayDeque<Runnable> waiting = new java.util.ArrayDeque<>();

	private Stage stage;
	private final StackPane root = new StackPane();
	private final StackPane pageHolder = new StackPane();
	private final StackPane question = new StackPane();
	private final VBox toasts = new VBox(8);
	private final List<Button> navButtons = new ArrayList<>();
	private final VBox profileList = new VBox(2);
	private final Label coins = label("", "coins");
	private final Button me = button("", "me", this::account);
	private String rounded = "";
	private String page = "Home";
	private boolean playing;
	private HomePage home;

	@Override
	public void start(Stage stage) throws Exception {
		this.stage = stage;
		for (int weight : new int[] {500, 600, 700}) {
			Font.loadFont(App.class.getResourceAsStream("/fonts/instrument-sans-" + weight + ".ttf"), 14);
		}
		skin = Skin.load();
		profiles = Profile.all();
		profile = profiles.stream().filter(p -> p.name.equals(settings.profile)).findFirst().orElse(profiles.getFirst());

		home = new HomePage(this);
		HBox.setHgrow(pageHolder, Priority.ALWAYS);
		pageHolder.setPadding(new Insets(26, 28, 28, 28));
		HBox body = new HBox(side(), pageHolder);
		toasts.setAlignment(Pos.BOTTOM_CENTER);
		toasts.setPadding(new Insets(0, 24, 30, 24));
		toasts.setPickOnBounds(false);
		question.getStyleClass().add("dim");
		question.setVisible(false);
		question.setOnMouseClicked(e -> {
			if (e.getTarget() == question) {
				ask();
			}
		});
		root.getChildren().addAll(body, question, toasts);

		Scene scene = new Scene(root, 1180, 740);
		scene.getStylesheets().add(App.class.getResource("/flow.css").toExternalForm());
		scene.addEventHandler(KeyEvent.KEY_PRESSED, e -> {
			// 1 to 7 switch pages, unless someone is typing.
			int slot = "1234567".indexOf(e.getText());
			if (!e.getText().isEmpty() && slot >= 0 && !question.isVisible() && !(scene.getFocusOwner() instanceof TextInputControl)) {
				navButtons.get(slot).fire();
			}
			if (e.getCode() == KeyCode.ESCAPE) {
				ask();
			}
		});
		stage.setTitle("Flow Client");
		stage.getIcons().add(new Image(App.class.getResourceAsStream("/flow.png")));
		stage.setMinWidth(1040);
		stage.setMinHeight(680);
		stage.setScene(scene);
		restyle();
		show(getParameters().getNamed().getOrDefault("page", "Home"));
		stage.setOnHidden(e -> {
			settings.save();
			HomeServer.stop();
		});
		stage.show();
		pageHolder.requestFocus();
		String shot = getParameters().getNamed().get("screenshot");
		if (shot != null) {
			if ("Account".equals(getParameters().getNamed().get("page"))) {
				home.addAccount();
			}
			PauseTransition wait = new PauseTransition(Duration.seconds(6));
			wait.setOnFinished(e -> Screenshot.save(scene, shot));
			wait.play();
		} else {
			resume();
			// Coming back from a game: pick up the coins earned there and who played.
			stage.focusedProperty().addListener((o, was, now) -> {
				if (now && session == null) {
					wardrobe.reload();
					header();
					meet();
				}
			});
			meet();
			if (settings.homeServer) {
				HomeServer.apply(settings, () -> Platform.runLater(() -> say("The Flow server couldn't start. Something else may be using its port.")));
			}
		}
	}

	/** False while nobody can see the window, so nothing moves and no power is used. */
	boolean awake() {
		return !playing && !stage.isIconified() && stage.isShowing();
	}

	// ---- the side of the window ----

	private Node side() {
		VBox pages = new VBox(2);
		for (String name : PAGES) {
			Button b = button(name, "nav", () -> show(name));
			b.setGraphic(Glyph.valueOf(name.toUpperCase(Locale.ROOT)).icon(18));
			b.setMaxWidth(Double.MAX_VALUE);
			navButtons.add(b);
			pages.getChildren().add(b);
		}
		Button add = button("", "bare", () -> show("Settings"));
		add.setGraphic(Glyph.PLUS.icon(16));
		add.setAccessibleText("New profile");
		add.setTooltip(new Tooltip("New profile"));
		Label title = label("Profiles", "side-title");
		title.setMaxWidth(Double.MAX_VALUE);
		HBox.setHgrow(title, Priority.ALWAYS);
		HBox head = new HBox(title, add);
		head.setAlignment(Pos.CENTER_LEFT);
		head.setPadding(new Insets(0, 0, 0, 12));
		ScrollPane list = new ScrollPane(profileList);
		list.setFitToWidth(true);
		VBox.setVgrow(list, Priority.ALWAYS);

		coins.setGraphic(coin(10));
		coins.setMinWidth(Label.USE_PREF_SIZE);
		me.setMinWidth(0);
		me.setMaxWidth(Double.MAX_VALUE);
		HBox.setHgrow(me, Priority.ALWAYS);
		HBox who = new HBox(me);
		who.setAlignment(Pos.CENTER_LEFT);
		who.getStyleClass().add("side-foot");
		VBox.setMargin(who, new Insets(0, -14, 0, -14));

		HBox logo = new HBox(Logo.of(26));
		logo.setPadding(new Insets(6, 0, 20, 12));
		VBox side = new VBox(logo, pages, head, list, who);
		VBox.setMargin(head, new Insets(20, 0, 6, 0));
		side.getStyleClass().add("side");
		side.setMinWidth(228);
		side.setPrefWidth(228);
		return side;
	}

	private void profileList() {
		profileList.getChildren().clear();
		for (Profile p : profiles) {
			Button b = button(p.name, "profile", () -> {
				choose(p);
				refresh();
			});
			if (p == profile) {
				b.getStyleClass().add("on");
			}
			b.setGraphic(Scenery.small(Scenery.of(p), 26, 26, 6));
			b.setMinWidth(0);
			b.setMaxWidth(Double.MAX_VALUE);
			profileList.getChildren().add(b);
		}
	}

	/** Brings the coins and the player at the top right up to date. */
	void header() {
		profileList();
		coins.setText(String.format(Locale.ENGLISH, "%,d", wardrobe.coins()) + " coins");
		int unit = 8;
		WritableImage face = new WritableImage(8 * unit, 8 * unit);
		face.getPixelWriter().setPixels(0, 0, 8 * unit, 8 * unit, PixelFormat.getIntArgbInstance(), skin.face(unit), 0, 8 * unit);
		ImageView view = new ImageView(face);
		view.setFitWidth(30);
		view.setFitHeight(30);
		Rectangle clip = new Rectangle(30, 30);
		clip.setArcWidth(16);
		clip.setArcHeight(16);
		view.setClip(clip);
		String called = session != null ? session.name() : settings.playerName.isEmpty() ? "Add account" : settings.playerName;
		VBox text = new VBox(1, label(called, "strong"), coins);
		text.setAlignment(Pos.CENTER_LEFT);
		HBox both = new HBox(10, view, text);
		both.setAlignment(Pos.CENTER_LEFT);
		me.setGraphic(both);
		me.setAccessibleText(called + ", " + coins.getText() + " coins");
	}

	private void account() {
		boolean own = !settings.microsoftAppId.isBlank();
		MenuItem sign = new MenuItem(session != null ? "Sign out" : "Sign in with Microsoft");
		sign.setDisable(session == null && !own);
		sign.setOnAction(e -> {
			if (session == null) {
				home.signIn();
			} else {
				home.signOut();
			}
		});
		MenuItem modrinth = new MenuItem("Use my Modrinth App account");
		modrinth.setVisible(session == null);
		modrinth.setOnAction(e -> home.addAccount());
		MenuItem export = new MenuItem("Export " + profile.name + " for the Modrinth App");
		export.setOnAction(e -> home.export());
		new ContextMenu(sign, modrinth, export).show(me, Side.TOP, 0, -6);
	}

	void loadSkin() {
		try {
			skin = Skin.load();
		} catch (IOException e) {
			System.err.println("Could not read the skin: " + e);
		}
		header();
	}

	// ---- navigation ----

	void show(String name) {
		page = name;
		for (Button b : navButtons) {
			b.getStyleClass().remove("on");
			if (b.getText().equals(name)) {
				b.getStyleClass().add("on");
			}
		}
		Node node = switch (name) {
			case "Mods" -> new ModsPage(this).view();
			case "Shop" -> new ShopPage(this).view();
			case "Skin" -> new SkinPage(this).view();
			case "Import" -> new ImportPage(this).view();
			case "Style" -> new StylePage(this).view();
			case "Settings" -> new SettingsPage(this).view();
			default -> home.view();
		};
		pageHolder.getChildren().setAll(node);
		header();
	}

	void refresh() {
		show(page);
	}

	/** Shows a question over the page, or puts the current one away when called with nothing. */
	void ask(Node... parts) {
		question.setVisible(parts.length > 0);
		question.getChildren().clear();
		if (parts.length > 0) {
			VBox card = panel(parts);
			card.getStyleClass().add("dialog");
			card.setMaxSize(430, Region.USE_PREF_SIZE);
			question.getChildren().add(card);
		}
	}

	/** Applies the settings' look to everything that is on screen. */
	void restyle() {
		Palette p = Palette.of(settings);
		root.setStyle(p.css(settings));
		home.restyle();
		// Small things get smaller corners than the cards they are on.
		long c = Math.round(settings.corners * 0.6);
		long big = Math.round(settings.corners * 0.9);
		String css = ".key, .text-field, .combo-box, .color-picker { -fx-background-radius: " + c + "; -fx-border-radius: " + c + "; }"
			+ ".panel, .block, .card, .good, .tile, .theme, .thumb, .thumb-on, .table, .segment { -fx-background-radius: " + big + "; -fx-border-radius: " + big + "; }";
		if (!css.equals(rounded) && root.getScene() != null) {
			String sheet = "data:text/css;base64," + Base64.getEncoder().encodeToString(css.getBytes(StandardCharsets.UTF_8));
			root.getScene().getStylesheets().removeIf(s -> s.startsWith("data:"));
			root.getScene().getStylesheets().add(sheet);
			rounded = css;
		}
	}
	// ---- shared pieces ----

	/** A page: its title and whatever belongs under it. */
	VBox sheet(Node... children) {
		return new VBox(18, children);
	}

	/** A surface that stands out from the page. */
	VBox panel(Node... children) {
		VBox box = new VBox(16, children);
		box.getStyleClass().add("panel");
		return box;
	}

	/** Lays cards out in two equal columns, with both cards of a row the same height. */
	static VBox halves(Node... cards) {
		VBox rows = new VBox(16);
		for (int i = 0; i < cards.length; i += 2) {
			GridPane row = new GridPane();
			row.setHgap(16);
			for (int c = 0; c < 2 && i + c < cards.length; c++) {
				ColumnConstraints half = new ColumnConstraints();
				half.setPercentWidth(50);
				row.getColumnConstraints().add(half);
				row.add(cards[i + c], c, 0);
			}
			rows.getChildren().add(row);
		}
		return rows;
	}

	/** Splits the page's width evenly, so lists fill it whatever size the window is. */
	static void columns(TilePane tiles, ScrollPane scroll, int count) {
		scroll.setFitToWidth(true);
		tiles.setPrefColumns(count);
		tiles.prefTileWidthProperty().bind(scroll.widthProperty().subtract(24 + 16 * (count - 1)).divide(count).map(v -> Math.floor(v.doubleValue())));
	}

	static Region gap() {
		Region gap = new Region();
		HBox.setHgrow(gap, Priority.ALWAYS);
		return gap;
	}

	/** A few choices next to each other of which one is on. */
	static HBox segment(Node... parts) {
		HBox box = new HBox(2, parts);
		box.getStyleClass().add("segment");
		box.setMaxHeight(Region.USE_PREF_SIZE);
		return box;
	}

	static ToggleButton pick(String text, boolean on, String style, Runnable choose) {
		ToggleButton b = new ToggleButton(text);
		b.getStyleClass().setAll("key", style);
		b.setMinWidth(ToggleButton.USE_PREF_SIZE);
		b.setSelected(on);
		b.setOnAction(e -> choose.run());
		return b;
	}

	static Label label(String text, String style) {
		Label l = new Label(text);
		l.setWrapText(true);
		if (!style.isEmpty()) {
			l.getStyleClass().add(style);
		}
		return l;
	}

	/** Flow's coin. It is ten pixels wide, so sizes that are a multiple of ten stay sharp. */
	static ImageView coin(int size) {
		return new ImageView(new Image(App.class.getResourceAsStream("/coin.png"), size, size, true, false));
	}

	/** A price with a coin in front of it, or plain text for something you already have. */
	static Label price(String text, boolean money) {
		Label l = label(text, money ? "price" : "muted");
		if (money) {
			l.setGraphic(coin(20));
		}
		return l;
	}

	static Button button(String text, String style, Runnable action) {
		Button b = new Button(text);
		b.getStyleClass().setAll("button", "key", style);
		b.setMinWidth(Button.USE_PREF_SIZE);
		b.setOnAction(e -> action.run());
		return b;
	}

	void say(String text) {
		Label l = new Label(text.length() > 220 ? text.substring(0, 217) + "..." : text);
		l.setWrapText(true);
		l.setMaxWidth(460);
		HBox box = new HBox(l);
		box.getStyleClass().add("toast");
		box.setMaxWidth(HBox.USE_PREF_SIZE);
		// Never more than two at once, and each one leaves by itself or when it is clicked.
		while (toasts.getChildren().size() > 1) {
			toasts.getChildren().removeFirst();
		}
		toasts.getChildren().add(box);
		FadeTransition in = new FadeTransition(Duration.millis(160), box);
		in.setFromValue(0);
		in.setToValue(1);
		FadeTransition out = new FadeTransition(Duration.millis(400), box);
		out.setToValue(0);
		out.setOnFinished(e -> toasts.getChildren().remove(box));
		SequentialTransition life = new SequentialTransition(in, new PauseTransition(Duration.seconds(Math.clamp(text.length() / 20.0, 3, 6))), out);
		life.play();
		box.setCursor(Cursor.HAND);
		box.setOnMouseClicked(e -> {
			life.stop();
			out.playFromStart();
		});
	}

	void open(String url) {
		getHostServices().showDocument(url);
	}

	void copy(String text) {
		ClipboardContent c = new ClipboardContent();
		c.putString(text);
		Clipboard.getSystemClipboard().setContent(c);
	}

	Stage stage() {
		return stage;
	}

	// ---- background work ----

	/** Runs slow work off the window's thread and brings the result or a readable error back. */
	<T> void work(Callable<T> job, Consumer<T> done, Runnable failed) {
		Thread.ofVirtual().start(() -> {
			try {
				T result = job.call();
				Platform.runLater(() -> done.accept(result));
			} catch (Exception e) {
				e.printStackTrace();
				Platform.runLater(() -> {
					say(readable(e));
					failed.run();
				});
			}
		});
	}

	private static String readable(Exception e) {
		if (e instanceof java.net.ConnectException || e instanceof java.net.http.HttpTimeoutException || e instanceof java.net.UnknownHostException) {
			return "Couldn't reach the internet. Check your connection and try again.";
		}
		return e instanceof IOException && e.getMessage() != null ? e.getMessage() : "Something went wrong: " + e;
	}

	/** Like work, but for jobs that change the profile, which must not overlap, so the next one waits its turn. Progress shows on the home page. */
	<T> void change(Job<T> job, Consumer<T> done) {
		if (working) {
			waiting.add(() -> change(job, done));
			return;
		}
		working = true;
		work(() -> job.run((what, share) -> Platform.runLater(() -> {
			if (working) {
				home.progress(what, share);
			}
		})), result -> {
			working = false;
			home.update();
			done.accept(result);
			next();
		}, () -> {
			working = false;
			home.update();
			refresh();
			next();
		});
	}

	private void next() {
		if (!working && !waiting.isEmpty()) {
			waiting.poll().run();
		}
	}

	interface Job<T> {
		T run(Net.Progress progress) throws Exception;
	}

	private void meet() {
		work(() -> ModrinthApp.meet(settings), fresh -> {
			if (fresh) {
				loadSkin();
				home.update();
			}
		}, () -> { });
	}

	private void resume() {
		if (Account.saved()) {
			work(() -> Account.resume(settings.microsoftAppId), s -> {
				session = s;
				loadSkin();
				home.update();
			}, () -> { });
		}
	}

	void choose(Profile p) {
		profile = p;
		settings.profile = p.name;
		settings.save();
		home.update();
	}

	void playing(boolean on) {
		if (settings.hideWhilePlaying) {
			// Hiding the last window would otherwise end the launcher, and with it the crash report.
			Platform.setImplicitExit(!on);
			if (on) {
				stage.hide();
			} else {
				stage.show();
			}
		}
		playing = on;
	}
}