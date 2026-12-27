package dev.flowza.launcher.ui;

import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.shape.SVGPath;
import javafx.scene.transform.Scale;

/** The Flow wordmark: the o is a round window with a wave in it. The app icon in art/icon.ps1 is the same o. */
final class Logo {
	private static final double HEIGHT = 100;
	private static final String LETTERS = "M8 100V36C8 12 21 0 44 0H56V19H46C34 19 28 25 28 36V41H51V59H28V100Z M63 0H83V100H63Z"
		+ "M127 32A34 34 0 1 1 127 100A34 34 0 1 1 127 32ZM127 45A21 21 0 1 0 127 87A21 21 0 1 0 127 45Z"
		+ "M164 32H185L193 70L201 32H215L223 70L231 32H252L236 100H214L208 73L202 100H180Z";
	private static final String WAVE = "M108.5 67C115 59 121 60 127 65S140 71 145.5 64A18.6 18.6 0 0 1 108.5 67Z";

	private Logo() {
	}

	static Node of(double height) {
		Group mark = new Group(shape(LETTERS, "logo"), shape(WAVE, "logo-wave"));
		mark.getTransforms().add(new Scale(height / HEIGHT, height / HEIGHT));
		mark.setAccessibleText("Flow");
		// The outer group makes layouts see the scaled size.
		return new Group(mark);
	}

	private static SVGPath shape(String path, String style) {
		SVGPath p = new SVGPath();
		p.setContent(path);
		p.getStyleClass().add(style);
		return p;
	}
}
