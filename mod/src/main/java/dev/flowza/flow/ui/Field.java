package dev.flowza.flow.ui;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.util.Util;

/** A place to type. */
public final class Field {
	private final int max;
	private final Consumer<String> done;
	private String text = "";
	private int caret;
	private boolean all;

	/** Runs an action when Enter is pressed. */
	public Field(int max, Consumer<String> done) {
		this.max = max;
		this.done = done;
	}

	/** Minecraft only hears letters after it was asked to. A screen says every frame whether someone is typing on it. */
	public static void listen(Object screen, boolean typing) {
		Minecraft.getInstance().textInputManager().onTextInputFocusChange(screen, typing);
	}

	public String text() {
		return text;
	}

	public void set(String value) {
		text = value.length() > max ? value.substring(0, max) : value;
		caret = text.length();
		all = false;
	}

	public void draw(GuiGraphicsExtractor g, Theme t, int x, int y, int w, int h, String hint, boolean focused) {
		if (focused) {
			// Where the keyboard of some languages shows its suggestions.
			Minecraft.getInstance().textInputManager().setTextInputArea(x, y, x + w, y + h);
			Draw.frame(g, x, y, w, h, 6, t.accent());
		}
		Draw.round(g, x, y, w, h, 6, t.deep());
		int ty = y + (h - 8) / 2;
		if (text.isEmpty() && !focused) {
			Draw.text(g, Draw.fit(hint, w - 12), x + 7, ty, t.muted());
			return;
		}
		g.enableScissor(x + 5, y, x + w - 5, y + h);
		int before = Draw.width(text.substring(0, caret));
		int moved = Math.max(0, before - (w - 18));
		if (all) {
			g.fill(x + 6 - moved, ty - 1, x + 8 - moved + Draw.width(text), ty + 10, Draw.alpha(t.accent(), 0.5f));
		}
		Draw.text(g, text, x + 7 - moved, ty, t.text());
		if (focused && Util.getMillis() / 500 % 2 == 0) {
			g.fill(x + 7 + before - moved, ty - 1, x + 8 + before - moved, ty + 9, t.accent());
		}
		g.disableScissor();
	}

	private void insert(String what) {
		if (all) {
			set("");
		}
		what = what.replaceAll("[\\r\\n\\t]+", " ");
		what = what.substring(0, Math.min(what.length(), max - text.length()));
		text = text.substring(0, caret) + what + text.substring(caret);
		caret += what.length();
	}

	public boolean typed(CharacterEvent event) {
		if (event.isAllowedChatCharacter()) {
			insert(event.codepointAsString());
		}
		return true;
	}

	/** True when the key meant something here, so nothing else should react to it. */
	public boolean key(KeyEvent event) {
		int key = event.key();
		if (event.isPaste()) {
			insert(Minecraft.getInstance().keyboardHandler.getClipboard());
		} else if (event.isCopy()) {
			Minecraft.getInstance().keyboardHandler.setClipboard(text);
		} else if (event.isSelectAll()) {
			all = !text.isEmpty();
		} else if (key == InputConstants.KEY_BACKSPACE) {
			if (all) {
				set("");
			} else if (caret > 0) {
				text = text.substring(0, caret - 1) + text.substring(caret);
				caret--;
			}
		} else if (key == InputConstants.KEY_DELETE) {
			if (all) {
				set("");
			} else if (caret < text.length()) {
				text = text.substring(0, caret) + text.substring(caret + 1);
			}
		} else if (event.isLeft()) {
			caret = Math.max(0, caret - 1);
			all = false;
		} else if (event.isRight()) {
			caret = Math.min(text.length(), caret + 1);
			all = false;
		} else if (key == InputConstants.KEY_HOME) {
			caret = 0;
			all = false;
		} else if (key == InputConstants.KEY_END) {
			caret = text.length();
			all = false;
		} else if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
			done.accept(text);
		} else {
			return !event.isEscape();
		}
		return true;
	}
}
