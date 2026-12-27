package dev.flowza.launcher.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.flowza.launcher.core.Modrinth;
import dev.flowza.launcher.core.Net;
import dev.flowza.launcher.core.Profile;
import dev.flowza.launcher.core.Settings;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.event.EventType;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.CheckBox;
import javafx.scene.image.ImageView;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.stage.Window;
import org.junit.jupiter.api.Test;

/** Opens the real window and presses the Mods page's buttons, in the test's own folder. */
class ModsPageTest {
	private static <T> T fx(Supplier<T> job) throws Exception {
		CompletableFuture<T> result = new CompletableFuture<>();
		Platform.runLater(() -> {
			try {
				result.complete(job.get());
			} catch (Throwable t) {
				result.completeExceptionally(t);
			}
		});
		return result.get(20, TimeUnit.SECONDS);
	}

	private static List<ButtonBase> buttons(String text) {
		return Window.getWindows().getFirst().getScene().getRoot().lookupAll(".key").stream()
			.filter(n -> n instanceof ButtonBase b && b.getText().equals(text)).map(n -> (ButtonBase) n).toList();
	}

	private static void until(String what, Supplier<Boolean> ready) throws Exception {
		for (int i = 0; i < 150; i++) {
			if (fx(ready)) {
				return;
			}
			Thread.sleep(200);
		}
		throw new AssertionError("Never happened: " + what);
	}

	private static void press(String text) throws Exception {
		until(text, () -> !buttons(text).isEmpty() && !buttons(text).getFirst().isDisabled());
		fx(() -> {
			buttons(text).getFirst().fire();
			return true;
		});
	}

	private static Person person() {
		return (Person) Window.getWindows().getFirst().getScene().getRoot().lookupAll("*").stream().filter(n -> n instanceof Person).findFirst().orElse(null);
	}

	/** Where the drawn player is: the left, right, top and bottom of the space they fill, and a sum of their colors. */
	private static long[] drawn() throws Exception {
		return fx(() -> {
			var image = ((ImageView) person().getChildrenUnmodifiable().getFirst()).getImage();
			long[] at = {Long.MAX_VALUE, 0, Long.MAX_VALUE, 0, 0};
			for (int y = 0; y < image.getHeight(); y++) {
				for (int x = 0; x < image.getWidth(); x++) {
					int color = image.getPixelReader().getArgb(x, y);
					if (color >>> 24 > 100) {
						at[0] = Math.min(at[0], x);
						at[1] = Math.max(at[1], x);
						at[2] = Math.min(at[2], y);
						at[3] = Math.max(at[3], y);
						at[4] = at[4] * 31 + color;
					}
				}
			}
			return at;
		});
	}

	private static MouseEvent mouse(EventType<MouseEvent> type, MouseButton button, double x, double y) {
		return new MouseEvent(type, x, y, x, y, button, 1, false, false, false, false, button == MouseButton.PRIMARY, false, button == MouseButton.SECONDARY, false, false, false, null);
	}

	/** With either button, and they stay where they are. */
	private static void draggingTurnsThePlayer() throws Exception {
		fx(() -> {
			Window.getWindows().getFirst().getScene().getRoot().lookupAll("*").stream()
				.filter(n -> n instanceof ButtonBase b && "Skin".equals(b.getText())).map(n -> (ButtonBase) n).findFirst().orElseThrow().fire();
			return true;
		});
		until("the player", () -> person() != null && ((ImageView) person().getChildrenUnmodifiable().getFirst()).getImage() != null);
		for (MouseButton button : new MouseButton[] {MouseButton.PRIMARY, MouseButton.SECONDARY}) {
			long[] before = drawn();
			fx(() -> {
				person().fireEvent(mouse(MouseEvent.MOUSE_PRESSED, button, 100, 100));
				person().fireEvent(mouse(MouseEvent.MOUSE_DRAGGED, button, 180, 130));
				return true;
			});
			Thread.sleep(1200);
			long[] after = drawn();
			assertNotEquals(before[4], after[4]);
			assertEquals((before[0] + before[1]) / 2.0, (after[0] + after[1]) / 2.0, 12);
			assertEquals((before[2] + before[3]) / 2.0, (after[2] + after[3]) / 2.0, 25);
		}
	}

	@Test
	void updatesSwitchesAndInstalls() throws Exception {
		assertTrue(Settings.HOME.endsWith("test-home"));
		Path dir = Settings.HOME.resolve("profiles/clicks");
		if (Files.exists(dir)) {
			try (var all = Files.walk(dir)) {
				for (Path p : all.sorted(java.util.Comparator.reverseOrder()).toList()) {
					Files.delete(p);
				}
			}
		}
		Profile p = Profile.create("clicks", "26.3");
		assertTrue(Modrinth.install(p, "fabric-api", Modrinth.Kind.MOD));
		var builds = Net.get("https://api.modrinth.com/v2/project/fabric-api/version?loaders=%5B%22fabric%22%5D&game_versions=%5B%2226.3%22%5D").getAsJsonArray();
		p.items.getFirst().version = builds.get(builds.size() - 1).getAsJsonObject().get("id").getAsString();
		p.speedPackInstalled = true;
		p.save();
		Settings settings = Settings.load();
		settings.profile = "clicks";
		settings.save();

		Thread.ofPlatform().daemon().start(() -> Application.launch(App.class, "--page=Mods"));
		for (int i = 0; i < 100 && Window.getWindows().isEmpty(); i++) {
			Thread.sleep(100);
		}
		press("Update 1 mod");
		until("up to date", () -> !buttons("Check for updates").isEmpty() && !buttons("Check for updates").getFirst().isDisabled());
		Profile now = Profile.all().stream().filter(x -> x.name.equals("clicks")).findFirst().orElseThrow();
		assertEquals(builds.get(0).getAsJsonObject().get("id").getAsString(), now.items.getFirst().version);

		fx(() -> {
			((CheckBox) Window.getWindows().getFirst().getScene().getRoot().lookupAll(".check-box").iterator().next()).fire();
			return true;
		});
		press("Turn off");
		assertFalse(now.enabled(now.items.getFirst()));
		press("Turn on");
		assertTrue(now.enabled(now.items.getFirst()));

		press("Browse");
		until("results", () -> buttons("Install").size() > 5);
		// Pressed together: the second one has to wait its turn instead of being refused.
		fx(() -> {
			var install = buttons("Install");
			install.get(0).fire();
			install.get(1).fire();
			return buttons("Waiting").size();
		});
		until("both installed", () -> buttons("Installed").size() >= 4);
		int files = Files.list(dir.resolve("mods")).toList().size();
		assertTrue(files >= 3, "Only " + files + " files");
		draggingTurnsThePlayer();
		fx(() -> {
			Window.getWindows().getFirst().hide();
			return true;
		});
	}
}
