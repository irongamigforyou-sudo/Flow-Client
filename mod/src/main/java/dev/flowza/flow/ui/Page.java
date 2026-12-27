package dev.flowza.flow.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** One page of the Flow menu. */
public abstract class Page {
	public final String name;
	public final Icon icon;

	protected Page(String name, Icon icon) {
		this.name = name;
		this.icon = icon;
	}

	/** Whether this player gets to see the page. */
	public boolean shown() {
		return true;
	}

	/** Draws the page and returns where it ends. */
	public abstract int draw(FlowScreen s, GuiGraphicsExtractor g, int x, int y, int w);
}
