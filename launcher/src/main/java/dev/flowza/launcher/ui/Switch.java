package dev.flowza.launcher.ui;

import javafx.animation.TranslateTransition;
import javafx.scene.control.ToggleButton;
import javafx.scene.shape.Circle;
import javafx.util.Duration;

/** An on and off switch. */
final class Switch extends ToggleButton {
	Switch(boolean on, String about) {
		Circle knob = new Circle(8);
		knob.getStyleClass().add("knob");
		knob.setTranslateX(on ? 16 : 0);
		getStyleClass().setAll("switch");
		setGraphic(knob);
		setSelected(on);
		setAccessibleText(about);
		selectedProperty().addListener((o, was, now) -> {
			TranslateTransition slide = new TranslateTransition(Duration.millis(120), knob);
			slide.setToX(now ? 16 : 0);
			slide.play();
		});
	}
}
