package dev.flowza.launcher.ui;

import dev.flowza.launcher.core.Settings;
import javafx.scene.paint.Color;

/** A theme: calm gray panels and keys, so that the accent, pictures and icons bring the color. The in-game mod has the same themes in the same order. */
record Palette(String name, Color deep, Color panel, Color key, Color accent, Color second, Color text, Color muted) {
	static final Palette[] ALL = {
		of("Tide", "15171B", "1D2025", "31353E", "2F7DFF", "FFC94A", "EDF0F5", "9BA3B1"),
		of("Cherry", "171417", "211D21", "3A333B", "FF5FA2", "FFD76E", "FAF4F8", "B9ABB6"),
		of("Ember", "171412", "211D1A", "3B332E", "FF7A2F", "FFD056", "FAF5F1", "BBAEA6"),
		of("Moss", "121615", "1B2120", "2F3937", "2BCB7A", "FFD056", "F0F7F4", "A5B5AF"),
		of("Frost", "F3F4F7", "FFFFFF", "E1E5EC", "2F6BF0", "A86800", "17202E", "55698A"),
	};

	private static Palette of(String name, String... c) {
		return new Palette(name, Color.web(c[0]), Color.web(c[1]), Color.web(c[2]), Color.web(c[3]), Color.web(c[4]), Color.web(c[5]), Color.web(c[6]));
	}

	static Palette of(Settings s) {
		Palette p = ALL[Math.floorMod(s.theme, ALL.length)];
		return s.accent.isEmpty() ? p : new Palette(p.name, p.deep, p.panel, p.key, Color.web(s.accent), p.second, p.text, p.muted);
	}

	/** Ink that stays readable on a solid color. */
	static Color on(Color c) {
		return c.getRed() * 0.299 + c.getGreen() * 0.587 + c.getBlue() * 0.114 > 0.62 ? Color.web("11161F") : Color.WHITE;
	}

	static String hex(Color c) {
		return String.format("#%02x%02x%02x", Math.round(c.getRed() * 255), Math.round(c.getGreen() * 255), Math.round(c.getBlue() * 255));
	}

	/** Colors and sizes that the stylesheet refers to by name. */
	String css(Settings s) {
		return "-deep: " + hex(deep) + "; -panel: " + hex(panel) + "; -raised: " + hex(panel.interpolate(key, 0.36)) + "; -line: " + hex(panel.interpolate(key, 0.62)) + "; -tint: " + hex(panel.interpolate(accent, 0.2)) + "; -tint-ink: " + hex(accent.interpolate(text, 0.35)) + "; -keycap: " + hex(key)
			+ "; -accent: " + hex(accent) + "; -on-accent: " + hex(on(accent)) + "; -second: " + hex(second) + "; -ink: " + hex(text) + "; -muted: " + hex(muted)
			+ "; -fx-font-size: " + s.textSize + "px;";
	}
}
