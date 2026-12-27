package dev.flowza.launcher.ui;

import static dev.flowza.launcher.ui.App.button;
import static dev.flowza.launcher.ui.App.label;

import dev.flowza.launcher.core.Importer;
import dev.flowza.launcher.core.Profile;
import java.io.File;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.TilePane;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;

/** Brings mods, settings and worlds over from another client. */
final class ImportPage {
	private final App app;
	private final VBox content = new VBox(20);
	private ScrollPane scroll;

	ImportPage(App app) {
		this.app = app;
	}

	Node view() {
		content.getChildren().setAll(label("Looking for other clients...", "muted"));
		app.work(Importer::find, this::sources, () -> { });
		scroll = new ScrollPane(content);
		scroll.setFitToWidth(true);
		VBox.setVgrow(scroll, Priority.ALWAYS);
		VBox sheet = app.sheet(label("Bring your stuff with you", "title"),
			label("Flow copies what you pick into " + app.profile.name + ". Your other client keeps everything.", "muted"), scroll);
		return sheet;

	}

	private void sources(List<Importer.Source> found) {
		content.getChildren().clear();
		if (found.isEmpty()) {
			content.getChildren().add(label("No other clients found in the usual places. You can pick a game folder yourself.", "muted"));
		}
		TilePane tiles = new TilePane(16, 16);
		App.columns(tiles, scroll, 3);
		tiles.prefTileHeightProperty().bind(tiles.prefTileWidthProperty().multiply(0).add(app.settings.textSize * 7.2));
		for (Importer.Source s : found) {
			Button tile = button("", "tile", () -> pick(s));
			tile.setGraphic(new VBox(6, label(s.name(), "heading"), label(s.client(), "muted"), label(summary(s), "strong")));
			tile.setAccessibleText(s.name() + ", " + s.client() + ", " + summary(s));
			tile.setMaxWidth(Double.MAX_VALUE);
			tiles.getChildren().add(tile);
		}
		content.getChildren().add(tiles);
		content.getChildren().add(button("Pick a folder", "quiet", () -> {
			DirectoryChooser chooser = new DirectoryChooser();
			File dir = chooser.showDialog(app.stage());
			if (dir != null) {
				Importer.Source s = Importer.at(dir.toPath());
				if (s.contents().isEmpty()) {
					app.say("That folder has no mods, settings or worlds in it.");
				} else {
					pick(s);
				}
			}
		}));
	}

	private static String summary(Importer.Source s) {
		Map<Importer.Part, Integer> c = s.contents();
		int mods = c.getOrDefault(Importer.Part.MODS, 0);
		int worlds = c.getOrDefault(Importer.Part.WORLDS, 0);
		return (mods == 1 ? "1 mod" : mods + " mods") + (worlds == 0 ? "" : worlds == 1 ? ", 1 world" : ", " + worlds + " worlds");
	}

	private void pick(Importer.Source s) {
		Map<Importer.Part, CheckBox> boxes = new LinkedHashMap<>();
		content.getChildren().setAll(label("From " + s.name(), "heading"));
		s.contents().forEach((part, count) -> {
			CheckBox box = new CheckBox(part.label + (count > 1 ? " (" + count + ")" : ""));
			// Screenshots and worlds can be large, so they start unticked.
			box.setSelected(part != Importer.Part.SCREENSHOTS && part != Importer.Part.WORLDS);
			boxes.put(part, box);
			content.getChildren().add(box);
		});
		content.getChildren().add(label("Mods are swapped for their " + app.profile.minecraft
			+ " versions. Anything Modrinth doesn't have for that version is copied but left off.", "muted"));
		HBox actions = new HBox(10, button("Copy into " + app.profile.name, "act", () -> {
			Set<Importer.Part> parts = EnumSet.noneOf(Importer.Part.class);
			boxes.forEach((part, box) -> {
				if (box.isSelected()) {
					parts.add(part);
				}
			});
			if (!parts.isEmpty()) {
				start(s, parts);
			}
		}), button("Back", "quiet", app::refresh));
		content.getChildren().add(actions);
	}

	private void start(Importer.Source s, Set<Importer.Part> parts) {
		if (app.working) {
			app.say("Flow is still busy with the last thing you asked for.");
			return;
		}
		Profile p = app.profile;
		var status = label("Starting...", "strong");
		content.getChildren().setAll(status);
		app.change(progress -> Importer.run(s, p, parts, (what, share) -> {
			progress.update(what, share);
			javafx.application.Platform.runLater(() -> status.setText(what));
		}), r -> {
			content.getChildren().setAll(label("Done", "title"), label("Copied: " + String.join(", ", r.done()) + ".", ""));
			if (parts.contains(Importer.Part.MODS)) {
				content.getChildren().add(label(r.modsMatched() + " mods installed for " + p.minecraft + ".", ""));
			}
			if (!r.modsOff().isEmpty()) {
				content.getChildren().add(label("No " + p.minecraft + " version on Modrinth, so these are off:\n" + String.join("\n", r.modsOff()), "muted"));
			}
			if (r.backup() != null) {
				content.getChildren().add(label("Files that were replaced are saved in " + r.backup(), "muted"));
			}
			content.getChildren().add(button("Import something else", "quiet", app::refresh));
		});
	}
}