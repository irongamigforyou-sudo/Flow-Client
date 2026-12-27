package dev.flowza.launcher.ui;

import static dev.flowza.launcher.ui.App.button;
import static dev.flowza.launcher.ui.App.label;

import dev.flowza.launcher.core.Game;
import dev.flowza.launcher.core.HomeServer;
import dev.flowza.launcher.core.Profile;
import dev.flowza.launcher.core.Settings;
import java.io.IOException;
import java.util.function.Consumer;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Slider;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/** Profiles, memory and accounts. */
final class SettingsPage {
	private final App app;
	private final Settings s;

	SettingsPage(App app) {
		this.app = app;
		this.s = app.settings;
	}

	Node view() {
		TextField name = new TextField();
		name.setPromptText("Name");
		name.setPrefWidth(170);
		ComboBox<String> version = new ComboBox<>();
		version.getItems().add(Profile.FLOW_VERSION);
		version.setValue(Profile.FLOW_VERSION);
		version.setPrefWidth(120);
		app.work(Game::versions, v -> {
			// Added below the version Flow is made for, which stays first and chosen.
			version.getItems().addAll(v.stream().filter(x -> !x.equals(Profile.FLOW_VERSION)).toList());
		}, () -> { });

		CheckBox speed = check("Add speed mods to " + app.profile.name, app.profile.speedPack, v -> {
			app.profile.speedPack = v;
			saveProfile();
		});

		int most = Math.max(2048, Settings.systemMemoryMb() - 3072);
		Label amount = label("", "muted");
		amount.setMinWidth(60);
		Slider memory = new Slider(2048, most, s.memoryMb);
		HBox.setHgrow(memory, Priority.ALWAYS);
		memory.setAccessibleText("Memory for Minecraft");
		memory.valueProperty().addListener((o, was, is) -> {
			s.memoryMb = (int) (Math.round(is.doubleValue() / 512) * 512);
			amount.setText(s.memoryMb / 1024.0 + " GB");
		});
		amount.setText(s.memoryMb / 1024.0 + " GB");
		HBox memoryRow = row("Memory", memory, amount);

		TextField server = new TextField(app.profile.server);
		server.setPromptText("Server address (optional)");
		server.focusedProperty().addListener((o, was, is) -> {
			if (!is) {
				app.profile.server = server.getText().strip();
				saveProfile();
			}
		});
		VBox playing = card("Playing", memoryRow, label("4 to 6 GB is best for most players. More can cause small freezes.", "muted"), speed, label("Join a server right away in " + app.profile.name, "strong"), server,
			check("Start in fullscreen", s.fullscreen, v -> s.fullscreen = v),
			check("Hide this window while playing", s.hideWhilePlaying, v -> s.hideWhilePlaying = v));
		VBox profile = card("New profile", new HBox(10, name, version), button("Create", "act", () -> {
			try {
				Profile p = Profile.create(name.getText().strip(), version.getValue());
				app.profiles = Profile.all();
				app.choose(app.profiles.stream().filter(x -> x.name.equals(p.name)).findFirst().orElse(p));
				app.show("Home");
			} catch (IOException e) {
				app.say(e.getMessage());
			}
		}), button("Open " + app.profile.name + "'s folder", "quiet", () -> app.open(app.profile.dir().toUri().toString())));
		VBox online = card("Online", label("Call server", "strong"), field(s.relay, "wss://...", v -> s.relay = v),
			check("Run the Flow server on this PC", s.homeServer, v -> {
				s.homeServer = v;
				server();
			}),
			label("Your Minecraft name", "strong"), field(s.minecraftName, "Opens the admin panel for you", v -> s.minecraftName = v),
			label("It runs while this window is open and only works for games on this PC. Friends can join once Flow has a server online.", "muted"),
			label("Microsoft app ID", "strong"), field(s.microsoftAppId, "From Microsoft Entra", v -> s.microsoftAppId = v));
		VBox java = card("Java", label("Extra Java options", "strong"),
			field(s.extraJvm, "Leave empty unless you know you need it", v -> s.extraJvm = v));
		java.getChildren().add(label("Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft.", "muted"));
		VBox body = App.halves(playing, profile, online, java);
		body.setPadding(new javafx.geometry.Insets(0, 16, 0, 0));
		ScrollPane scroll = new ScrollPane(body);
		scroll.setFitToWidth(true);
		VBox.setVgrow(scroll, Priority.ALWAYS);
		return app.sheet(label("Settings", "title"), scroll);

	}

	private void server() {
		HomeServer.apply(s, () -> Platform.runLater(() -> app.say("The Flow server couldn't start. Something else may be using its port.")));
	}

	private void saveProfile() {
		try {
			app.profile.save();
		} catch (IOException e) {
			app.say("Couldn't save the profile.");
		}
	}

	private static VBox card(String title, Node... controls) {
		VBox box = new VBox(18, label(title, "heading"));
		box.getChildren().addAll(controls);
		box.getStyleClass().add("block");
		return box;
	}

	private static HBox row(String text, Node... controls) {
		Label l = label(text, "strong");
		l.setMinWidth(70);
		HBox box = new HBox(12, l);
		box.getChildren().addAll(controls);
		box.setAlignment(Pos.CENTER_LEFT);
		return box;
	}

	private CheckBox check(String text, boolean on, Consumer<Boolean> set) {
		CheckBox box = new CheckBox(text);
		box.setSelected(on);
		box.setOnAction(e -> {
			set.accept(box.isSelected());
			s.save();
		});
		return box;
	}

	private TextField field(String value, String hint, Consumer<String> set) {
		TextField f = new TextField(value);
		f.setPromptText(hint);
		f.textProperty().addListener((o, was, is) -> set.accept(is.strip()));
		f.focusedProperty().addListener((o, was, is) -> {
			if (!is) {
				s.save();
			}
		});
		return f;
	}
}