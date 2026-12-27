package dev.flowza.calltest;

import dev.flowza.flow.ui.Field;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import org.lwjgl.sdl.SDLKeyboard;

/** Types the way a keyboard does. Minecraft drops every letter unless the window was asked to listen for text. */
final class Typing {
	private Typing() {
	}

	static boolean listening() {
		return SDLKeyboard.SDL_TextInputActive(Minecraft.getInstance().getWindow().handle());
	}

	/** Clicks the first text box of the open menu. */
	static void clickBox() {
		try {
			var screen = Minecraft.getInstance().gui.screen();
			for (Object spot : (List<?>) read(dev.flowza.flow.ui.FlowScreen.class, "spots", screen)) {
				if (read(spot.getClass(), "field", spot) != null) {
					double x = (int) read(spot.getClass(), "x", spot) + 9;
					double y = (int) read(spot.getClass(), "y", spot) + 9;
					screen.mouseClicked(new MouseButtonEvent(x, y, new MouseButtonInfo(0, 0)), false);
					return;
				}
			}
			throw new IllegalStateException("no text box");
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	static void type(String text) {
		if (listening()) {
			Minecraft.getInstance().keyboardHandler.textInput(Minecraft.getInstance().getWindow().handle(), text);
		}
	}

	static String typed() {
		try {
			Field field = (Field) read(dev.flowza.flow.ui.FlowScreen.class, "typing", Minecraft.getInstance().gui.screen());
			return field == null ? "" : field.text();
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	/** Puts the caret into the box of a screen that keeps track of it with a flag. */
	static void flag(String name) {
		try {
			var screen = Minecraft.getInstance().gui.screen();
			var f = screen.getClass().getDeclaredField(name);
			f.setAccessible(true);
			f.setBoolean(screen, true);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	private static Object read(Class<?> type, String name, Object from) throws ReflectiveOperationException {
		var f = type.getDeclaredField(name);
		f.setAccessible(true);
		return f.get(from);
	}
}
