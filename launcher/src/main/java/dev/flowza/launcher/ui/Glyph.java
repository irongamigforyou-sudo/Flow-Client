package dev.flowza.launcher.ui;

import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.SVGPath;

/** Thin line icons on a grid of 20 by 20. */
enum Glyph {
	HOME("M3 9L10 3L17 9V16.5H12.2V11.5H7.8V16.5H3Z"),
	MODS("M10 2.5L16.8 6.2V13.8L10 17.5L3.2 13.8V6.2ZM3.2 6.2L10 10L16.8 6.2M10 10V17.5"),
	SHOP("M4 6.5H16L17 17H3ZM7 9V5.5A3 3 0 0 1 13 5.5V9"),
	SKIN("M10 3A3.2 3.2 0 1 1 10 9.4A3.2 3.2 0 1 1 10 3M3.5 17C3.8 13.8 6.4 12.2 10 12.2S16.2 13.8 16.5 17"),
	IMPORT("M10 3V12M6.2 8.4L10 12.2L13.8 8.4M3 13V16.5H17V13"),
	STYLE("M10 3C10 3 4.8 8.6 4.8 12.2A5.2 5.2 0 0 0 15.2 12.2C15.2 8.6 10 3 10 3ZM7.6 12.4A2.5 2.5 0 0 0 10 14.8"),
	SETTINGS("M3 6H10M14.5 6H17M12.2 3.8V8.2M3 14H5.5M10 14H17M7.8 11.8V16.2"),
	PLUS("M10 4.5V15.5M4.5 10H15.5"),
	TRASH("M3.5 5.5H16.5M8 5.5V3.2H12V5.5M5.2 5.5L6 16.8H14L14.8 5.5M8.5 8.8V13.5M11.5 8.8V13.5"),
	DOWNLOAD("M10 3V12M6.2 8.4L10 12.2L13.8 8.4M4 16.5H16"),
	HEART("M10 16.5L3.8 10.2A3.8 3.8 0 0 1 10 5.8A3.8 3.8 0 0 1 16.2 10.2Z"),
	CLOCK("M10 3A7 7 0 1 1 10 17A7 7 0 1 1 10 3M10 6V10L12.8 11.8"),
	UPDATE("M16.2 8A6.6 6.6 0 0 0 4.4 6.6M4 3.2V6.9H7.7M3.8 12A6.6 6.6 0 0 0 15.6 13.4M16 16.8V13.1H12.3"),
	SEARCH("M9 3.5A5.5 5.5 0 1 1 9 14.5A5.5 5.5 0 1 1 9 3.5M13 13L17 17"),
	FOLDER("M2.8 5H8L9.8 7H17.2V16H2.8Z"),
	PLAY("M6 3.8L16 10L6 16.2Z"),
	CHECK("M4.5 10.5L8.3 14.2L15.5 6.5");

	private final String path;

	Glyph(String path) {
		this.path = path;
	}

	Node icon(double size) {
		SVGPath shape = new SVGPath();
		shape.setContent(path);
		shape.getStyleClass().add(this == PLAY ? "glyph-solid" : "glyph");
		// The clear square keeps every icon the same size, whatever its shape.
		Rectangle room = new Rectangle(20, 20);
		room.setOpacity(0);
		Group drawn = new Group(room, shape);
		drawn.setScaleX(size / 20);
		drawn.setScaleY(size / 20);
		return new Group(drawn);
	}
}
