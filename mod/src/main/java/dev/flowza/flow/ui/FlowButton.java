package dev.flowza.flow.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;

/** A button on the title screen. With an icon, the label stands next to it. */
public class FlowButton extends AbstractWidget {
	private final Runnable action;
	private final Icon icon;
	/** Filled with the accent color. */
	private final boolean strong;
	private float warm;
	private long last;

	public FlowButton(int x, int y, int width, int height, Icon icon, boolean strong, Component label, Runnable action) {
		super(x, y, width, height, label);
		this.icon = icon;
		this.strong = strong;
		this.action = action;
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
		Theme t = Theme.get();
		long now = Util.getMillis();
		warm += ((active && isHoveredOrFocused() ? 1 : 0) - warm) * Math.min(1, (now - last) / 70f);
		last = now;
		int face = strong ? t.accent() : t.raised();
		int ink = !active ? t.muted() : Theme.on(face);
		g.pose().pushMatrix();
		g.pose().translate(getX(), getY());
		g.fill(-1, -1, width + 1, height + 1, isFocused() && !isHovered() ? 0xFFFFFFFF : 0xFF000000);
		Draw.button(g, 0, 0, width, height, Draw.hot(face, warm * 1.4f), false);
		String label = getMessage().getString();
		if (icon == null) {
			Draw.center(g, Draw.fit(label, width - 8), width / 2, (height - 8) / 2, ink);
		} else if (label.isEmpty()) {
			Draw.icon(g, icon, width / 2f, height / 2f, 10, ink);
		} else {
			Draw.icon(g, icon, 12, height / 2f, 10, ink);
			Draw.text(g, Draw.fit(label, width - 28), 23, (height - 8) / 2, ink);
		}
		g.pose().popMatrix();
	}

	@Override
	public void playDownSound(SoundManager sounds) {
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		action.run();
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (active && visible && event.isSelection()) {
			action.run();
			return true;
		}
		return false;
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		defaultButtonNarrationText(output);
	}
}
