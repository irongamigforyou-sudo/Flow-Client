package dev.flowza.launcher.ui;

import static dev.flowza.launcher.ui.App.button;
import static dev.flowza.launcher.ui.App.gap;
import static dev.flowza.launcher.ui.App.label;
import static dev.flowza.launcher.ui.App.pick;
import static dev.flowza.launcher.ui.App.segment;

import dev.flowza.launcher.core.Modrinth;
import dev.flowza.launcher.core.Profile;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import javafx.animation.PauseTransition;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Tooltip;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Rectangle;

/** What a profile has, with its updates, and everything on Modrinth that can be added to it. */
final class ModsPage {
	private static final Map<Modrinth.Kind, List<String>> TAGS = Map.of(
		Modrinth.Kind.MOD, List.of("optimization", "utility", "adventure", "decoration", "equipment", "food", "game-mechanics", "library", "magic", "management", "mobs", "social", "storage", "technology", "transportation", "worldgen"),
		Modrinth.Kind.RESOURCE_PACK, List.of("vanilla-like", "simplistic", "realistic", "themed", "combat", "tweaks", "decoration", "gui", "items", "blocks", "entities", "audio", "16x", "32x", "64x", "128x"),
		Modrinth.Kind.SHADER, List.of("vanilla-like", "realistic", "semi-realistic", "fantasy", "cartoon", "potato", "low", "medium", "high", "screenshot", "shadows", "reflections", "path-tracing", "colored-lighting"));

	private enum Show {
		ALL("All"), MODS("Mods"), PACKS("Resource packs"), SHADERS("Shaders"), UPDATES("Updates"), OFF("Turned off");

		final String title;

		Show(String title) {
			this.title = title;
		}
	}

	/** The last look for updates of each profile, so going back and forth between pages doesn't repeat it. */
	private record Known(String versions, Instant at, Modrinth.Updates updates) {
	}

	private static final Map<String, Known> KNOWN = new HashMap<>();
	private static boolean browsing = Boolean.getBoolean("flow.browse");
	private static Modrinth.Kind kind = Modrinth.Kind.MOD;
	private static Modrinth.Sort sort = Modrinth.Sort.DOWNLOADS;
	private static final Set<String> tags = new LinkedHashSet<>();
	private static String query = "";
	private static Show show = Show.ALL;

	private final App app;
	private final VBox list = new VBox(10);
	private final HBox chips = new HBox(4);
	private final HBox head = new HBox(12);
	private final HBox actions = new HBox(8);
	private final Label total = label("", "muted");
	private final ScrollPane scroll = new ScrollPane(list);
	private final Set<Profile.Item> chosen = new LinkedHashSet<>();
	private String filter = "";
	private boolean checking;
	private int offset;
	private boolean moreToLoad;
	/** Only the newest search may fill the list; slower older ones are dropped. */
	private int searchId;

	ModsPage(App app) {
		this.app = app;
	}

	Node view() {
		Label name = label(app.profile.name, "title");
		name.setWrapText(false);
		VBox who = new VBox(2, name, label("Fabric, Minecraft " + app.profile.minecraft, "muted"));
		who.setAlignment(Pos.CENTER_LEFT);
		HBox top = new HBox(16, Scenery.small(Scenery.of(app.profile), 48, 48, 10), who, gap(), segment(tab("Installed", !browsing, () -> browsing = false), tab("Browse", browsing, () -> browsing = true)));
		top.setAlignment(Pos.CENTER_LEFT);

		scroll.setFitToWidth(true);
		list.setPadding(new Insets(0, 14, 4, 0));
		VBox.setVgrow(scroll, Priority.ALWAYS);
		HBox.setHgrow(scroll, Priority.ALWAYS);
		chips.setAlignment(Pos.CENTER_LEFT);
		actions.setAlignment(Pos.CENTER_LEFT);
		head.setAlignment(Pos.CENTER_LEFT);
		return browsing ? browse(top) : installed(top);
	}

	private ToggleButton tab(String text, boolean on, Runnable choose) {
		return pick(text, on, "part", () -> {
			choose.run();
			app.refresh();
		});
	}

	private TextField searchField(String hint, String text, java.util.function.Consumer<String> done) {
		TextField search = new TextField(text);
		search.setPromptText(hint);
		HBox.setHgrow(search, Priority.ALWAYS);
		PauseTransition typing = new PauseTransition(javafx.util.Duration.millis(browsing ? 300 : 60));
		typing.setOnFinished(e -> done.accept(search.getText().strip()));
		search.textProperty().addListener(o -> typing.playFromStart());
		return search;
	}

	// ---- installed ----

	private Node installed(Node top) {
		int n = app.profile.items.size();
		HBox bar = new HBox(12, searchField("Search " + n + " installed", "", v -> {
			filter = v.toLowerCase(Locale.ROOT);
			fill();
		}), actions);
		bar.setAlignment(Pos.CENTER_LEFT);
		head.getStyleClass().add("table-head");
		head.setMinHeight(42);
		fill();
		look(false);
		list.setSpacing(0);
		list.setPadding(Insets.EMPTY);
		VBox table = new VBox(head, scroll);
		table.getStyleClass().add("table");
		VBox.setVgrow(table, Priority.ALWAYS);
		return app.sheet(top, bar, chips, table);
	}

	private static String versions(Profile p) {
		return p.minecraft + p.items.stream().map(i -> i.version).sorted().collect(Collectors.joining(","));
	}

	private Modrinth.Updates updates() {
		Known known = KNOWN.get(app.profile.name);
		return known == null || !known.versions.equals(versions(app.profile)) ? new Modrinth.Updates(Map.of(), Map.of()) : known.updates;
	}

	/** Looks for updates in the background when the page opens, or again when asked to. */
	private void look(boolean asked) {
		Profile p = app.profile;
		Known known = KNOWN.get(p.name);
		String now = versions(p);
		if (p.items.isEmpty() || checking || !asked && known != null && known.versions.equals(now) && known.at.isAfter(Instant.now().minusSeconds(600))) {
			return;
		}
		checking = true;
		fill();
		List<Profile.Item> items = List.copyOf(p.items);
		app.work(() -> Modrinth.check(items, p.minecraft), found -> {
			checking = false;
			KNOWN.put(p.name, new Known(now, Instant.now(), found));
			if (app.profile == p) {
				fill();
				if (asked && found.builds().isEmpty()) {
					app.say("Everything is up to date.");
				}
			}
		}, () -> {
			checking = false;
			fill();
		});
	}

	private boolean shown(Profile.Item item, Show s, Modrinth.Updates updates) {
		return switch (s) {
			case ALL -> true;
			case MODS -> item.folder.equals("mods");
			case PACKS -> item.folder.equals("resourcepacks");
			case SHADERS -> item.folder.equals("shaderpacks");
			case UPDATES -> updates.builds().containsKey(item.project);
			case OFF -> !app.profile.enabled(item);
		};
	}

	private void fill() {
		Modrinth.Updates updates = updates();
		List<Profile.Item> items = List.copyOf(app.profile.items);
		chosen.retainAll(items);
		int ready = updates.builds().size();

		actions.getChildren().clear();
		if (ready > 0) {
			actions.getChildren().add(button(ready == 1 ? "Update 1 mod" : "Update all (" + ready + ")", "act", () -> update(List.copyOf(updates.builds().keySet()))));
		} else if (!items.isEmpty()) {
			Button check = button(checking ? "Checking..." : "Check for updates", "quiet", () -> look(true));
			check.setDisable(checking);
			actions.getChildren().add(check);
		}
		if (!app.profile.speedPackInstalled) {
			actions.getChildren().add(button("Add speed mods", "quiet", this::speedPack));
		}
		actions.getChildren().add(button("Add content", ready > 0 ? "quiet" : "act", () -> {
			browsing = true;
			app.refresh();
		}));

		chips.getChildren().clear();
		for (Show s : Show.values()) {
			long count = items.stream().filter(i -> shown(i, s, updates)).count();
			if (count > 0 || s == Show.ALL) {
				chips.getChildren().add(pick(s.title + "  " + count, show == s, "filter", () -> {
					show = s;
					fill();
				}));
			} else if (show == s) {
				show = Show.ALL;
				fill();
				return;
			}
		}

		List<Profile.Item> rows = items.stream().filter(i -> shown(i, show, updates) && (i.title + " " + i.file).toLowerCase(Locale.ROOT).contains(filter))
			.sorted((a, b) -> a.title.compareToIgnoreCase(b.title)).toList();
		list.getChildren().clear();
		if (rows.isEmpty()) {
			Label none = label(items.isEmpty() ? "Nothing here yet. The speed mods come by themselves the first time you play. For anything else, press Add content." : "Nothing matches that.", "muted");
			none.setPadding(new Insets(20, 4, 20, 4));
			list.getChildren().add(none);
		}
		rows.forEach(item -> list.getChildren().add(row(item, updates)));
		head(rows, updates);
	}

	/** Column names, or what can be done with the ticked rows. */
	private void head(List<Profile.Item> rows, Modrinth.Updates updates) {
		CheckBox all = new CheckBox();
		all.setAccessibleText("Tick everything");
		all.setSelected(!rows.isEmpty() && chosen.containsAll(rows));
		all.setOnAction(e -> {
			if (all.isSelected()) {
				chosen.addAll(rows);
			} else {
				chosen.clear();
			}
			fill();
		});
		head.setVisible(!rows.isEmpty());
		head.getChildren().setAll(all);
		if (chosen.isEmpty()) {
			Label version = label("Version", "muted");
			version.setPrefWidth(230);
			version.setMinWidth(230);
			Region end = new Region();
			end.setMinWidth(181);
			head.getChildren().addAll(label("Name", "muted"), gap(), version, end);
			return;
		}
		List<Profile.Item> picked = List.copyOf(chosen);
		head.getChildren().addAll(label(picked.size() + " selected", "strong"), gap());
		List<String> old = picked.stream().map(i -> i.project).filter(updates.builds()::containsKey).toList();
		if (!old.isEmpty()) {
			head.getChildren().add(small("Update " + old.size(), "act", () -> update(old)));
		}
		head.getChildren().addAll(small("Turn on", "quiet", () -> turn(picked, true)), small("Turn off", "quiet", () -> turn(picked, false)),
			small("Remove", "danger", () -> app.ask(label("Remove " + picked.size() + (picked.size() == 1 ? " item?" : " items?"), "title"),
				label("They are deleted from " + app.profile.name + ". You can add them again from Browse.", "muted"),
				new HBox(12, button("Remove", "danger", () -> {
					app.ask();
					remove(picked);
				}), button("Keep", "quiet", app::ask)))));
	}

	private static Button small(String text, String style, Runnable action) {
		Button b = button(text, style, action);
		b.getStyleClass().add("small");
		return b;
	}

	private Node row(Profile.Item item, Modrinth.Updates updates) {
		CheckBox tick = new CheckBox();
		tick.setAccessibleText("Select " + item.title);
		tick.setSelected(chosen.contains(item));
		tick.setOnAction(e -> {
			if (tick.isSelected()) {
				chosen.add(item);
			} else {
				chosen.remove(item);
			}
			double at = scroll.getVvalue();
			fill();
			scroll.setVvalue(at);
		});
		Label title = label(item.title, "strong");
		title.setWrapText(false);
		VBox text = new VBox(2, title);
		if (item.dependency) {
			text.getChildren().add(label("Needed by another mod", "muted"));
		}
		text.setAlignment(Pos.CENTER_LEFT);
		text.setMinWidth(0);
		HBox.setHgrow(text, Priority.ALWAYS);

		String number = updates.numbers().getOrDefault(item.project, item.number == null ? "" : item.number);
		Label now = label(number.isEmpty() ? item.file : number, "strong");
		now.setWrapText(false);
		boolean old = updates.builds().containsKey(item.project);
		Label under = label(old ? "New: " + updates.number(item.project) : item.file, old ? "new" : "muted");
		under.setWrapText(false);
		VBox version = new VBox(2, now, under);
		version.setAlignment(Pos.CENTER_LEFT);
		version.setMinWidth(230);
		version.setPrefWidth(230);
		version.setMaxWidth(230);

		StackPane update = new StackPane();
		update.setMinWidth(90);
		if (old) {
			update.getChildren().add(small("Update", "tint", () -> update(List.of(item.project))));
		}
		Switch on = new Switch(app.profile.enabled(item), "Use " + item.title);
		on.setOnAction(e -> turn(List.of(item), on.isSelected()));
		Button remove = button("", "bare", () -> remove(List.of(item)));
		remove.setGraphic(Glyph.TRASH.icon(17));
		remove.setAccessibleText("Remove " + item.title);
		remove.setTooltip(new Tooltip("Remove"));

		HBox row = new HBox(12, tick, picture(item.icon, item.title, 36), text, version, update, on, remove);
		row.setAlignment(Pos.CENTER_LEFT);
		row.getStyleClass().add("row");
		if (!on.isSelected()) {
			title.setOpacity(0.55);
			version.setOpacity(0.55);
		}
		return row;
	}

	private void turn(List<Profile.Item> items, boolean on) {
		try {
			for (Profile.Item item : items) {
				app.profile.setEnabled(item, on);
			}
		} catch (IOException e) {
			app.say("Couldn't change that. Close Minecraft first if it's running.");
		}
		double at = scroll.getVvalue();
		fill();
		scroll.setVvalue(at);
	}

	private void remove(List<Profile.Item> items) {
		try {
			for (Profile.Item item : items) {
				app.profile.remove(item);
			}
			app.say(items.size() == 1 ? items.getFirst().title + " is removed." : items.size() + " removed.");
		} catch (IOException e) {
			app.say("Couldn't remove that. Close Minecraft first if it's running.");
		}
		app.refresh();
	}

	private void update(Collection<String> projects) {
		Profile p = app.profile;
		Modrinth.Updates updates = updates();
		actions.getChildren().getFirst().setDisable(true);
		app.say(projects.size() == 1 ? "Updating..." : "Updating " + projects.size() + "...");
		app.change(progress -> Modrinth.update(p, updates, projects, progress), n -> {
			app.say(n == 1 ? "1 update is in." : n + " updates are in.");
			app.refresh();
		});
	}

	private void speedPack() {
		Profile p = app.profile;
		app.say("Adding speed mods...");
		app.change(progress -> Modrinth.installSpeedPack(p, progress), missing -> {
			app.say(missing.isEmpty() ? "Speed mods are in." : "Added, except for " + String.join(", ", missing) + ", which don't support "
				+ p.minecraft + " yet.");
			app.refresh();
		});
	}

	// ---- browsing ----

	private Node browse(Node top) {
		ComboBox<Modrinth.Sort> order = new ComboBox<>();
		order.getItems().setAll(Modrinth.Sort.values());
		order.setValue(sort);
		order.setMinWidth(180);
		order.setOnAction(e -> {
			sort = order.getValue();
			search();
		});
		HBox bar = new HBox(12, searchField("Search Modrinth", query, v -> {
			// Words are best sorted by how well they match, until another order is picked.
			if (query.isEmpty() != v.isEmpty()) {
				sort = v.isEmpty() ? Modrinth.Sort.DOWNLOADS : Modrinth.Sort.RELEVANCE;
				var chosenOrder = order.getOnAction();
				order.setOnAction(null);
				order.setValue(sort);
				order.setOnAction(chosenOrder);
			}
			query = v;
			search();
		}), order);
		bar.setAlignment(Pos.CENTER_LEFT);

		String[] names = {"Mods", "Resource packs", "Shaders"};
		for (Modrinth.Kind k : Modrinth.Kind.values()) {
			chips.getChildren().add(pick(names[k.ordinal()], kind == k, "filter", () -> {
				if (kind != k) {
					tags.clear();
				}
				kind = k;
				app.refresh();
			}));
		}
		chips.getChildren().addAll(gap(), total);

		VBox side = new VBox(1, label("Categories", "strong"));
		side.getChildren().getFirst().setStyle("-fx-padding: 0 0 6 10;");
		for (String tag : TAGS.get(kind)) {
			ToggleButton b = pick(nice(tag), tags.contains(tag), "category", () -> { });
			b.setMaxWidth(Double.MAX_VALUE);
			b.setOnAction(e -> {
				if (b.isSelected()) {
					tags.add(tag);
				} else {
					tags.remove(tag);
				}
				search();
			});
			side.getChildren().add(b);
		}
		ScrollPane sideScroll = new ScrollPane(side);
		sideScroll.setFitToWidth(true);
		sideScroll.setMinWidth(172);
		sideScroll.setPrefWidth(172);
		// The next results come by themselves near the end of the list.
		scroll.vvalueProperty().addListener((o, was, now) -> {
			if (moreToLoad && now.doubleValue() > 0.85) {
				moreToLoad = false;
				offset += 20;
				load(false);
			}
		});
		search();
		HBox body = new HBox(20, scroll, sideScroll);
		VBox.setVgrow(body, Priority.ALWAYS);
		return app.sheet(top, bar, chips, body);
	}

	private static String nice(String tag) {
		return Character.toUpperCase(tag.charAt(0)) + tag.substring(1).replace('-', ' ');
	}

	private void search() {
		offset = 0;
		moreToLoad = false;
		load(true);
	}

	private void load(boolean replace) {
		int id = ++searchId;
		Modrinth.Kind k = kind;
		String q = query;
		Modrinth.Sort s = sort;
		List<String> t = List.copyOf(tags);
		int from = offset;
		if (list.getChildren().isEmpty()) {
			list.getChildren().add(label("Looking...", "muted"));
		}
		app.work(() -> Modrinth.search(q, k, app.profile.minecraft, s, t, from), found -> {
			if (id != searchId) {
				return;
			}
			if (replace) {
				list.getChildren().clear();
				scroll.setVvalue(0);
			}
			total.setText(String.format(Locale.ENGLISH, "%,d for %s", found.total(), app.profile.minecraft));
			if (found.total() == 0) {
				list.getChildren().add(label("Nothing found for Minecraft " + app.profile.minecraft + ". Try fewer categories.", "muted"));
			}
			found.hits().forEach(h -> list.getChildren().add(result(h, k)));
			moreToLoad = from + 20 < found.total();
		}, () -> {
			if (id == searchId && replace) {
				list.getChildren().setAll(button("Try again", "quiet", this::search));
			}
		});
	}

	private Node result(Modrinth.Hit hit, Modrinth.Kind k) {
		Button title = button(hit.title(), "name", () -> app.open(hit.page()));
		title.setTooltip(new Tooltip("Open its page on Modrinth"));
		title.setMinWidth(0);
		Label by = label("by " + hit.author(), "muted");
		by.setWrapText(false);
		HBox names = new HBox(8, title, by);
		names.setAlignment(Pos.BASELINE_LEFT);
		Label about = label(hit.description(), "about");
		about.setMinHeight(0);
		about.setMaxHeight(app.settings.textSize * 2.75);
		HBox marks = new HBox(6);
		hit.tags().stream().filter(TAGS.get(k)::contains).limit(4)
			.forEach(t -> marks.getChildren().add(label(nice(t), "tag")));
		VBox text = new VBox(6, names, about, marks);
		text.setMinWidth(0);
		HBox.setHgrow(text, Priority.ALWAYS);

		Label downloads = label(count(hit.downloads()), "count");
		downloads.setGraphic(Glyph.DOWNLOAD.icon(15));
		downloads.setTooltip(new Tooltip("Downloads"));
		Label follows = label(count(hit.follows()), "count");
		follows.setGraphic(Glyph.HEART.icon(15));
		follows.setTooltip(new Tooltip("Followers"));
		Label updated = label(ago(hit.updated()), "count");
		updated.setGraphic(Glyph.CLOCK.icon(15));
		updated.setTooltip(new Tooltip("Last update"));
		HBox counts = new HBox(12, downloads, follows);
		counts.setAlignment(Pos.CENTER_RIGHT);
		VBox end = new VBox(8, add(app, hit, k), counts, updated);
		end.setAlignment(Pos.TOP_RIGHT);
		end.setMinWidth(156);
		HBox row = new HBox(16, picture(hit.icon(), hit.title(), 56), text, end);
		row.getStyleClass().add("card");
		return row;
	}

	private static String ago(Instant then) {
		long days = Math.max(0, Duration.between(then, Instant.now()).toDays());
		return days == 0 ? "today" : days == 1 ? "yesterday" : days < 14 ? days + " days ago" : days < 60 ? days / 7 + " weeks ago"
			: days < 730 ? days / 30 + " months ago" : days / 365 + " years ago";
	}

	/** The key that adds a mod to the current profile. Several can be pressed one after another. */
	static Button add(App app, Modrinth.Hit hit, Modrinth.Kind k) {
		Button add = button("Install", "tint", () -> { });
		if (app.profile.find(hit.id()) != null) {
			done(add);
		}
		add.setOnAction(e -> {
			Profile p = app.profile;
			add.setText(app.working ? "Waiting" : "Installing");
			add.setDisable(true);
			app.change(progress -> {
				progress.update("Adding " + hit.title(), -1);
				javafx.application.Platform.runLater(() -> add.setText("Installing"));
				return Modrinth.install(p, hit.id(), k);
			}, ok -> {
				if (ok) {
					done(add);
					app.say(hit.title() + " is in " + p.name + ".");
				} else {
					add.setText("Not available");
				}
			});
		});
		return add;
	}

	private static void done(Button add) {
		add.setText("Installed");
		add.setDisable(true);
		add.getStyleClass().setAll("button", "key", "have");
	}

	private static String count(long n) {
		return n >= 1_000_000 ? String.format(Locale.ENGLISH, "%.1fM", n / 1e6) : n >= 1000 ? n / 1000 + "K" : "" + n;
	}

	/** A mod's icon, or its first letter until there is one. */
	static Node picture(String icon, String title, int size) {
		StackPane picture = new StackPane();
		picture.setMinSize(size, size);
		picture.setMaxSize(size, size);
		picture.setStyle("-fx-background-color: -keycap; -fx-background-radius: 9;");
		if (icon != null && icon.startsWith("https://cdn.modrinth.com/")) {
			ImageView image = new ImageView();
			image.setFitWidth(size);
			image.setFitHeight(size);
			Rectangle clip = new Rectangle(size, size);
			clip.setArcWidth(18);
			clip.setArcHeight(18);
			image.setClip(clip);
			Node letter = label(title.isEmpty() ? "?" : title.substring(0, 1), "strong");
			picture.getChildren().addAll(letter, image);
			letter.visibleProperty().bind(image.imageProperty().isNull());
			Icons.load(icon, image::setImage);
		} else {
			picture.getChildren().add(label(title.isEmpty() ? "?" : title.substring(0, 1), "strong"));
		}
		return picture;
	}
}
