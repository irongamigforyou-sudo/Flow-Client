package dev.flowza.launcher;

import dev.flowza.launcher.ui.App;
import javafx.application.Application;

/** Separate from the JavaFX class so the launcher starts from a plain classpath. */
public final class Main {
	private Main() {
	}

	public static void main(String[] args) {
		System.setProperty("prism.lcdtext", "false");
		Application.launch(App.class, args);
	}
}